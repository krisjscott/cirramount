package dev.cloudmount;

import dev.cloudmount.config.*;
import dev.cloudmount.storage.*;

import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.*;

/** Called by the user service at login; the mounts themselves remain independent rclone daemons. */
public final class AutoMountMain {
    private AutoMountMain() { }

    public static void main(String[] args) throws Exception {
        AppPaths root = AppPaths.system();
        PrivateFiles.directory(root.configDir());
        try (FileChannel channel = FileChannel.open(root.configDir().resolve("app.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             FileLock lock = channel.tryLock()) {
            if (lock == null) return; // The open GUI handles enabled connections on its own startup.
            mountEnabled(root);
        }
    }

    private static void mountEnabled(AppPaths root) throws Exception {
        AccountStore accounts = new AccountStore(root);
        MountRegistry registry = new MountRegistry(accounts, System.err::println);
        Set<String> enabled = new AutoMountStore(root).enabled();
        List<String> failures = new ArrayList<>();
        for (CloudAccount account : accounts.list()) {
            if (!enabled.contains(account.id())) continue;
            try {
                AppPaths paths = accounts.paths(account);
                if (!Files.exists(paths.credentials())) throw new IllegalStateException("The connection needs setup.");
                if (registry.service(account).restore()) continue;
                registry.mount(account, new SettingsStore(paths).load());
            } catch (Exception e) {
                failures.add(account.name() + ": " + e.getMessage());
            }
        }
        if (!failures.isEmpty()) throw new IllegalStateException("Could not auto mount: " + String.join("; ", failures));
    }
}
