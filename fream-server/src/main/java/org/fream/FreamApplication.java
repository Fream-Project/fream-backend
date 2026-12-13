package org.fream;

import org.fream.plugin.launch.PluginBeanNameGenerator;
import org.fream.plugin.launch.PluginBootstrap;
import org.fream.plugin.launch.PluginDirectory;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.scheduling.annotation.EnableAsync;

import java.io.Closeable;
import java.io.IOException;
import java.util.concurrent.TimeUnit;

/**
 * Main application class of the Fream backend
 * Plugin launcher decides before Spring starts which jars of plugins/ get loaded, Spring runs with a class loader seeing them
 * Restart from the plugin menu closes Spring and starts it again in the same process, java -jar and systemd alike
 */
@Slf4j
@SpringBootApplication
@EnableAsync
public class FreamApplication {

	private static final Object LOCK = new Object();
	private static String[] startArgs = new String[0];
	private static PluginDirectory startDirectory;
	private static ConfigurableApplicationContext current;
	private static boolean restarting;

	/**
	 * Starts the backend with the plugin directory of the environment
	 * @param args: String array command line arguments
	 */
	public static void main(String[] args) {
		start(args, PluginDirectory.fromEnvironment());
	}

	/**
	 * Starts the backend with the plugins of a directory, tests start it the same way
	 * @param args: String array command line arguments
	 * @param pluginDirectory: PluginDirectory with the plugin jars
	 * @return ConfigurableApplicationContext started
	 */
	public static ConfigurableApplicationContext start(String[] args, PluginDirectory pluginDirectory) {
		return start(args, pluginDirectory, false);
	}

	/**
	 * Helper Method: Starts the backend
	 * @param args: String array command line arguments
	 * @param pluginDirectory: PluginDirectory with the plugin jars
	 * @param withoutPlugins: boolean safe mode without plugins, used when a restart with plugins failed
	 * @return ConfigurableApplicationContext started
	 */
	static ConfigurableApplicationContext start(String[] args, PluginDirectory pluginDirectory, boolean withoutPlugins) {
		PluginBootstrap.Launch launch = withoutPlugins
				? PluginBootstrap.withoutPlugins(pluginDirectory, FreamApplication.class.getClassLoader())
				: PluginBootstrap.launch(pluginDirectory, FreamApplication.class.getClassLoader());
		Thread.currentThread().setContextClassLoader(launch.classLoader());
		SpringApplication application = new SpringApplication(new DefaultResourceLoader(launch.classLoader()), FreamApplication.class);
		application.setBeanNameGenerator(new PluginBeanNameGenerator());
		application.addInitializers(context -> context.getBeanFactory().registerSingleton("pluginLaunch", launch));
		ConfigurableApplicationContext context = application.run(args);
		synchronized (LOCK) {
			startArgs = args.clone();
			startDirectory = pluginDirectory;
			current = context;
		}
		// closed from outside by shutdown or test, a restart must not touch a closed context
		context.addApplicationListener((org.springframework.context.event.ContextClosedEvent event) -> {
			synchronized (LOCK) {
				if (current == event.getApplicationContext()) {
					current = null;
				}
			}
		});
		return context;
	}

	/**
	 * Running context if started through start, not in SpringBootTest tests
	 * @return ConfigurableApplicationContext or null
	 */
	public static ConfigurableApplicationContext currentContext() {
		synchronized (LOCK) {
			return current;
		}
	}

	/**
	 * Restarts Spring in this process on an own thread, new plugin decision and class loader
	 * Delay lets the HTTP answer go out first
	 * @param delayMillis: long wait before the restart
	 * @return false if not started through start or a restart already runs
	 */
	public static boolean restart(long delayMillis) {
		ConfigurableApplicationContext old;
		String[] args;
		PluginDirectory directory;
		synchronized (LOCK) {
			if (current == null || restarting || !current.isActive()) {
				return false;
			}
			restarting = true;
			old = current;
			args = startArgs.clone();
			directory = startDirectory;
		}
		Thread thread = new Thread(() -> {
			try {
				TimeUnit.MILLISECONDS.sleep(delayMillis);
				ClassLoader oldLoader = old.getClassLoader();
				log.info("[Restart] stopping");
				old.close();
				if (oldLoader instanceof Closeable closeable && oldLoader != FreamApplication.class.getClassLoader()) {
					try {
						closeable.close();
					} catch (IOException e) {
						log.warn("[Restart] old plugin class loader not closed", e);
					}
				}
				try {
					start(args, directory, false);
					log.info("[Restart] started");
				} catch (RuntimeException e) {
					log.error("[Restart] start with plugins failed, starting WITHOUT plugins", e);
					start(args, directory, true);
				}
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			} finally {
				synchronized (LOCK) {
					restarting = false;
				}
			}
		}, "fream-restart");
		// keeps the JVM alive between the old and the new context
		thread.setDaemon(false);
		thread.start();
		return true;
	}
}
