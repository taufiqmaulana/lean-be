package dev.mcoder.base.user;

import dev.mcoder.base.permission.AppPermission;
import dev.mcoder.base.role.AppRole;
import io.quarkus.elytron.security.common.BcryptUtil;
import io.quarkus.logging.Log;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.transaction.Transactional;
import java.util.HashSet;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/** On an empty database, creates the menu, an Administrator role with all of it, and `admin`. */
@ApplicationScoped
class Seed {

    @ConfigProperty(name = "app.admin.password")
    String adminPassword;

    @Transactional
    void onStart(@Observes StartupEvent event) {
        if (AppUser.count() > 0) return;

        var administrator = new AppRole();
        administrator.name = "Administrator";
        administrator.description = "Full access";
        administrator.permissions = new HashSet<>();
        administrator.permissions.add(permission("Dashboard", 0, null, "LayoutDashboard", "/"));
        var admin = permission("Administration", 10, null, "ShieldCheck", null);
        administrator.permissions.add(admin);
        administrator.permissions.add(permission("Users", 0, admin, "Users", "/users"));
        administrator.permissions.add(permission("Groups", 1, admin, "Network", "/groups"));
        administrator.permissions.add(permission("Roles", 2, admin, "KeyRound", "/roles"));
        administrator.permissions.add(permission("Permissions", 3, admin, "ListTree", "/permissions"));
        administrator.permissions.add(permission("Sessions", 4, admin, "MonitorSmartphone", "/sessions"));
        administrator.persist();

        var user = new AppUser();
        user.username = "admin";
        user.name = "Administrator";
        user.passwordHash = BcryptUtil.bcryptHash(adminPassword);
        user.roles.add(administrator);
        user.persist();
        Log.info("Created the admin user and default menu");
    }

    private static AppPermission permission(String name, int position, AppPermission parent, String icon, String path) {
        var permission = new AppPermission();
        permission.name = name;
        permission.position = position;
        permission.parent = parent;
        permission.icon = icon;
        permission.path = path;
        permission.persist();
        return permission;
    }
}
