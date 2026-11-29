package dev.cloudmount.storage;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.cloudmount.config.AppPaths;
import dev.cloudmount.config.PrivateFiles;
import dev.cloudmount.rclone.CommandRunner;

import java.io.IOException;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;

/** Per-account login preferences; the user systemd unit starts the headless launcher. */
public final class AutoMountStore {
    public static final String UNIT = "cirramount-automount.service";
    private final Path file;
    private final ServiceControl service;
    private final ObjectMapper json = new ObjectMapper();

    public AutoMountStore(AppPaths root) {
        this(root, AutoMountStore::syncSystemd);
    }

    public AutoMountStore(AppPaths root, ServiceControl service) {
        file = root.configDir().resolve("auto-mount.json");
        this.service = service;
    }

    public synchronized Set<String> enabled() throws IOException {
        if (!Files.exists(file)) return Set.of();
        var ids = json.readTree(file.toFile());
        if (!ids.isArray()) throw new IOException("Saved auto-mount preferences are invalid.");
        Set<String> result = new HashSet<>();
        for (var id : ids) {
            String value = id.asText("");
            if (!value.equals("legacy") && !value.matches("[0-9a-f-]{36}"))
                throw new IOException("Saved auto-mount preferences are invalid.");
            result.add(value);
        }
        return Set.copyOf(result);
    }

    public synchronized boolean isEnabled(CloudAccount account) throws IOException {
        return enabled().contains(account.id());
    }

    public synchronized void setEnabled(CloudAccount account, boolean enabled) throws Exception {
        Set<String> before = enabled();
        Set<String> after = new HashSet<>(before);
        if (enabled) after.add(account.id());
        else after.remove(account.id());
        if (after.equals(before)) return;
        write(after);
        try {
            service.setEnabled(!after.isEmpty());
        } catch (Exception failure) {
            write(before);
            throw failure;
        }
    }

    public synchronized void remove(CloudAccount account) throws Exception {
        if (isEnabled(account)) setEnabled(account, false);
    }

    private void write(Set<String> ids) throws IOException {
        PrivateFiles.write(file, json.writerWithDefaultPrettyPrinter().writeValueAsString(new TreeSet<>(ids)));
    }

    private static void syncSystemd(boolean any) throws Exception {
        var reload = new CommandRunner().run(List.of("systemctl", "--user", "daemon-reload"), Map.of(), Duration.ofSeconds(15));
        if (reload.exitCode() != 0)
            throw new IOException("Could not reload the user systemd manager. Sign in to a systemd desktop session and retry.");
        var command = new CommandRunner().run(List.of("systemctl", "--user", any ? "enable" : "disable", UNIT), Map.of(), Duration.ofSeconds(15));
        if (command.exitCode() != 0)
            throw new IOException("Could not " + (any ? "enable" : "disable") + " mount at login. Install CirraMount's systemd user unit and ensure a user session is active.");
    }

    @FunctionalInterface
    public interface ServiceControl {
        void setEnabled(boolean enabled) throws Exception;
    }
}
