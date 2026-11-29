package dev.cloudmount.config;

import dev.cloudmount.rclone.CommandRunner;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Protects rclone's writable config with a password held by the desktop Secret Service. */
public final class ConfigSecurity {
    private static final Duration TIMEOUT = Duration.ofSeconds(60);
    private static final String HEADER = "# Encrypted rclone configuration";
    private static final String SECRET_TOOL = "/usr/bin/secret-tool";

    private ConfigSecurity() { }

    private static String secretTool() {
        return System.getProperty("cirramount.secret-tool", SECRET_TOOL);
    }

    public static boolean available() {
        return Files.isExecutable(Path.of(secretTool()));
    }

    public static boolean encrypted(Path file) throws IOException {
        if (!Files.exists(file)) return false;
        try (var input = Files.newInputStream(file)) {
            byte[] prefix = input.readNBytes(HEADER.length());
            return new String(prefix, StandardCharsets.US_ASCII).equals(HEADER);
        }
    }

    private static String key(Path configDir) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(configDir.toAbsolutePath().normalize().toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }

    public static String passwordCommand(AppPaths owner) {
        return passwordCommand(owner.configDir());
    }

    public static String passwordCommand(Path configDir) {
        return secretTool() + " lookup application cirramount config " + key(configDir);
    }

    public static Map<String, String> environment(AppPaths owner) {
        return Map.of("RCLONE_PASSWORD_COMMAND", passwordCommand(owner));
    }

    public static Map<String, String> environment(Path configDir) {
        return Map.of("RCLONE_PASSWORD_COMMAND", passwordCommand(configDir));
    }

    public static void saveMountPassword(AppPaths owner, String password) throws IOException {
        if (!available()) throw new IOException("Desktop keyring tools are unavailable.");
        Process store = new ProcessBuilder(secretTool(), "store", "--label=CirraMount mount control", "application", "cirramount",
                "mount", key(owner.configDir())).start();
        try (var input = store.getOutputStream()) {
            input.write(password.getBytes(StandardCharsets.US_ASCII));
        }
        try {
            if (!store.waitFor(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)) {
                store.destroyForcibly();
                throw new IOException("The desktop keyring did not respond. Unlock it and retry.");
            }
            if (store.exitValue() != 0) throw new IOException("Could not save mount control credentials in the desktop keyring.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while storing mount credentials.", e);
        }
    }

    public static String loadMountPassword(AppPaths owner) throws IOException {
        if (!available()) throw new IOException("Desktop keyring tools are unavailable. Install libsecret tools and unlock the keyring.");
        Process lookup = new ProcessBuilder(secretTool(), "lookup", "application", "cirramount", "mount", key(owner.configDir())).start();
        lookup.getOutputStream().close();
        try {
            if (!lookup.waitFor(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)) {
                lookup.destroyForcibly();
                throw new IOException("The desktop keyring did not respond. Unlock it and retry.");
            }
            String password = new String(lookup.getInputStream().readAllBytes(), StandardCharsets.US_ASCII).strip();
            if (lookup.exitValue() != 0 || password.length() < 32)
                throw new IOException("Could not unlock this mount. Unlock the desktop keyring and retry.");
            return password;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while unlocking mount credentials.", e);
        }
    }

    public static void forgetMountPassword(AppPaths owner) throws IOException {
        clear(owner, "mount");
    }

    public static void protect(String binary, Path file, AppPaths owner) throws Exception {
        if (!available() || encrypted(file)) return;
        String item = key(owner.configDir());
        Process lookup = new ProcessBuilder(secretTool(), "lookup", "application", "cirramount", "config", item).start();
        lookup.getOutputStream().close();
        if (!lookup.waitFor(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)) {
            lookup.destroyForcibly();
            throw new IOException("The desktop keyring did not respond. Unlock it and retry.");
        }
        byte[] existing = lookup.getInputStream().readAllBytes();
        if (lookup.exitValue() != 0 || existing.length == 0) {
            byte[] random = new byte[40];
            new SecureRandom().nextBytes(random);
            String password = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
            Process store = new ProcessBuilder(secretTool(), "store", "--label=CirraMount rclone configuration", "application", "cirramount", "config", item).start();
            try (var input = store.getOutputStream()) {
                input.write(password.getBytes(StandardCharsets.US_ASCII));
            }
            if (!store.waitFor(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)) {
                store.destroyForcibly();
                throw new IOException("The desktop keyring did not respond. Unlock it and retry.");
            }
            if (store.exitValue() != 0) throw new IOException("Could not save the config key in the desktop keyring. Unlock the keyring and retry.");
        }
        var command = new CommandRunner().run(List.of(binary, "config", "encryption", "set", "--config", file.toString(), "--ask-password=false"),
                environment(owner), TIMEOUT);
        if (command.exitCode() != 0 || !encrypted(file))
            throw new IOException("Could not encrypt the rclone configuration. The original connection has been retained.");
    }

    public static void protectExisting(String binary, AppPaths owner) throws Exception {
        if (!available() || encrypted(owner.credentials())) return;
        Path staging = PrivateFiles.temporaryDirectory(owner.configDir());
        Path candidate = staging.resolve("rclone.conf");
        try {
            PrivateFiles.write(candidate, Files.readString(owner.credentials()));
            protect(binary, candidate, owner);
            PrivateFiles.write(owner.credentials(), Files.readString(candidate));
        } finally {
            Files.deleteIfExists(candidate);
            Files.deleteIfExists(staging);
        }
    }

    public static String read(AppPaths owner) throws IOException {
        Path file = owner.credentials();
        if (!encrypted(file)) return Files.readString(file);
        String binary = new SettingsStore(owner).load().rcloneBinary();
        try {
            var result = new CommandRunner().run(List.of(binary, "config", "show", "--config", file.toString(), "--ask-password=false"),
                    environment(owner), TIMEOUT);
            if (result.exitCode() != 0) throw new IOException("Could not unlock this connection. Unlock your desktop keyring and retry.");
            return result.output();
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Could not unlock this connection. Unlock your desktop keyring and retry.", e);
        }
    }

    public static void forget(AppPaths owner) throws IOException {
        clear(owner, "config");
        clear(owner, "mount");
    }

    private static void clear(AppPaths owner, String attribute) throws IOException {
        if (!available()) return;
        try {
            Process clear = new ProcessBuilder(secretTool(), "clear", "application", "cirramount", attribute, key(owner.configDir())).start();
            clear.getOutputStream().close();
            if (!clear.waitFor(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)) {
                clear.destroyForcibly();
                throw new IOException("The desktop keyring did not respond. Unlock it and retry.");
            }
            String message = new String(clear.getErrorStream().readAllBytes(), StandardCharsets.UTF_8).strip();
            if (clear.exitValue() != 0 && !message.isBlank())
                throw new IOException("Could not remove this connection's key from the desktop keyring.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while removing the connection key.", e);
        }
    }
}
