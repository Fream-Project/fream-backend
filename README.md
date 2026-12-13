# Fream backend

The Fream server (`fream-server`, a Spring Boot application with the admin panel) and the plugin API
(`fream-plugin-api`, the interfaces plugins build against). The game packer `fream-packer.sh` is packed into the
server jar.

## Build and run

Needs JDK 26. Node for the admin panel is downloaded by the build.

```bash
./mvnw install                    # builds and tests both modules, puts fream-plugin-api into the local Maven repository
./mvnw -pl fream-server spring-boot:run
```

A server started in this folder keeps its data in `data/` and its plugins in `plugins/` (both ignored by git).

## Plugins

Plugins live in their own repositories (`fream-plugin-*`, templates `fream-example-*`). They depend on
`org.fream:fream-plugin-api` in the version of the server. Some server tests load built plugins: clone the plugin
repositories next to this one and build them (`./mvnw package` there), otherwise these tests are skipped.

## Documentation

View the full documentation in the Repository `fream-doc`.

## License

CC BY-NC-SA 4.0, see `LICENSE` and `NOTICE`.
