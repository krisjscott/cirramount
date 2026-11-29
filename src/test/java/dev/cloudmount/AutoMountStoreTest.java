package dev.cloudmount;

import dev.cloudmount.config.AppPaths;
import dev.cloudmount.storage.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class AutoMountStoreTest {
    @TempDir Path temp;

    @Test
    void preferencesFollowServiceAndRollBackIfEnableFails() throws Exception {
        AppPaths paths = new AppPaths(temp.resolve("config"), temp.resolve("cache"), temp.resolve("state"));
        CloudAccount first = new CloudAccount(UUID.randomUUID().toString(), "First", Provider.GOOGLE, "");
        CloudAccount second = new CloudAccount(UUID.randomUUID().toString(), "Second", Provider.GOOGLE, "");
        List<Boolean> commands = new ArrayList<>();
        AutoMountStore store = new AutoMountStore(paths, commands::add);
        store.setEnabled(first, true);
        store.setEnabled(second, true);
        assertEquals(Set.of(first.id(), second.id()), store.enabled());
        store.setEnabled(first, false);
        store.setEnabled(second, false);
        assertEquals(List.of(true, true, true, false), commands);
        assertTrue(store.enabled().isEmpty());

        AutoMountStore failing = new AutoMountStore(paths, enabled -> { throw new IOException("systemd unavailable"); });
        assertThrows(IOException.class, () -> failing.setEnabled(first, true));
        assertTrue(failing.enabled().isEmpty());
    }
}
