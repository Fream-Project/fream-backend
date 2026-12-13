package org.fream.plugin;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Endpoint method or all endpoints of a controller class need ALL of these rights
 * Without login 401, without the right 403 with error PERMISSION_DENIED and the permission key
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequiresPermission {

    /**
     * Needed rights
     * @return String array of right keys
     */
    String[] value();
}
