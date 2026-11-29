package dev.cloudmount;

import dev.cloudmount.config.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.*;

import static org.junit.jupiter.api.Assertions.*;

class ConfigSecurityTest {
    @TempDir Path temp;

    @Test
    void configAndMountControlAreEncryptedAndRecoveredThroughKeyring() throws Exception {
        Path secretTool = temp.resolve("secret-tool");
        Path items = temp.resolve("items");
        Files.createDirectories(items);
        Files.writeString(secretTool, "#!/bin/sh\n" +
                "action=$1; shift\n" +
                "for arg in \"$@\"; do before=$last; last=$arg; done\n" +
                "item='" + items + "/'\"$before\"'_'\"$last\"\n" +
                "case $action in\n" +
                "  store) cat > \"$item\" ;;\n" +
                "  lookup) cat \"$item\" ;;\n" +
                "  clear) rm -f \"$item\" ;;\n" +
                "esac\n");
        secretTool.toFile().setExecutable(true);
        System.setProperty("cirramount.secret-tool", secretTool.toString());
        try {
            AppPaths paths = new AppPaths(temp.resolve("config"), temp.resolve("cache"), temp.resolve("state"));
            Path rclone = Path.of("tools/rclone").toAbsolutePath();
            new SettingsStore(paths).save(new MountSettings(rclone.toString(), temp.resolve("mount").toString(), paths.cacheDir().toString(), 20, 72, 5));
            PrivateFiles.write(paths.credentials(), "[cloudmount]\ntype = local\ncloudmount_cache_id = 5ce08975-064d-4b7a-b78d-a0179217d89e\n");
            ConfigSecurity.protect(rclone.toString(), paths.credentials(), paths);
            assertTrue(ConfigSecurity.encrypted(paths.credentials()));
            assertFalse(Files.readString(paths.credentials()).contains("cloudmount_cache_id"));
            assertTrue(ConfigSecurity.read(paths).contains("cloudmount_cache_id = 5ce08975"));

            String password = "long-synthetic-control-password-for-test-only";
            ConfigSecurity.saveMountPassword(paths, password);
            assertEquals(password, ConfigSecurity.loadMountPassword(paths));
            ConfigSecurity.forget(paths);
            assertThrows(Exception.class, () -> ConfigSecurity.read(paths));

            PrivateFiles.write(paths.credentials(), "[cloudmount]\ntype = local\ncloudmount_cache_id = migrated\n");
            ConfigSecurity.protectExisting(rclone.toString(), paths);
            assertTrue(ConfigSecurity.encrypted(paths.credentials()));
            assertTrue(ConfigSecurity.read(paths).contains("cloudmount_cache_id = migrated"));
        } finally {
            System.clearProperty("cirramount.secret-tool");
        }
    }
}
