package dev.cloudmount;

import dev.cloudmount.config.AppPaths;
import dev.cloudmount.rclone.CommandRunner;
import dev.cloudmount.storage.AccountStore;
import dev.cloudmount.storage.AwsS3SignIn;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AwsS3SignInTest {
    @TempDir Path temp;

    @Test void browserLoginListsBucketsAndSavesRefreshableProfileWithoutKeys() throws Exception {
        Path aws = executable("aws", """
                #!/bin/sh
                case "$1" in
                  --version) echo 'aws-cli/2.42.0 Python/3.13 Linux/amd64' ;;
                  login) exit 0 ;;
                  s3api) echo '{"Buckets":[{"Name":"photos","BucketRegion":"eu-west-1"},{"Name":"backups"}]}' ;;
                  *) exit 1 ;;
                esac
                """);
        Path rclone = executable("rclone", "#!/bin/sh\nexit 0\n");
        AppPaths paths = new AppPaths(temp.resolve("config"), temp.resolve("cache"), temp.resolve("state"));
        var signer = new AwsS3SignIn(aws.toString(), new CommandRunner());

        var session = signer.signIn("us-east-1");
        assertEquals("photos", session.buckets().getFirst().name());
        assertEquals("eu-west-1", session.buckets().getFirst().region());
        assertEquals("us-east-1", session.buckets().get(1).region());
        var accounts = new AccountStore(paths);
        var account = signer.connect(accounts, "Photos", session, session.buckets().getFirst(), rclone.toString());
        AppPaths scoped = accounts.paths(account);

        assertEquals("photos", account.remotePath());
        assertEquals(session.profile(), AwsS3SignIn.savedProfile(scoped).orElseThrow().name());
        assertTrue(AwsS3SignIn.commandEnvironment(scoped).containsKey(CommandRunner.CLEAN_AWS_ENV));
        String config = Files.readString(scoped.credentials());
        assertTrue(config.contains("env_auth = true"));
        assertTrue(config.contains("region = eu-west-1"));
        assertFalse(config.contains("access_key_id"));
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(scoped.credentials())));
        try (var files = Files.list(paths.configDir())) {
            assertEquals(1, files.count(), "Temporary verification config must be removed");
        }
    }

    @Test void rejectsMissingOrOlderAwsCliBeforeChangingConnection() throws Exception {
        var missing = new AwsS3SignIn(temp.resolve("missing-aws").toString(), new CommandRunner());
        assertTrue(assertThrows(Exception.class, () -> missing.signIn("us-east-1")).getMessage().contains("v2.32"));
        Path old = executable("old-aws", "#!/bin/sh\necho 'aws-cli/2.31.0'\n");
        assertTrue(assertThrows(Exception.class, () -> new AwsS3SignIn(old.toString(), new CommandRunner()).signIn("us-east-1"))
                .getMessage().contains("v2.32"));
    }

    @Test void failedBucketReadDoesNotCreateAConnection() throws Exception {
        Path rclone = executable("failed-rclone", "#!/bin/sh\nexit 1\n");
        var accounts = new AccountStore(new AppPaths(temp.resolve("config"), temp.resolve("cache"), temp.resolve("state")));
        var signer = new AwsS3SignIn(temp.resolve("missing-aws").toString(), new CommandRunner());
        var session = new AwsS3SignIn.Session("cirramount-abcdef123456", "us-east-1", List.of());

        assertThrows(Exception.class, () -> signer.connect(accounts, "Photos", session,
                new AwsS3SignIn.Bucket("photos", "us-east-1"), rclone.toString()));
        assertTrue(accounts.list().isEmpty());
    }

    @Test void awsLoginCommandsDoNotInheritOrInjectAwsCredentialOverrides() throws Exception {
        var result = new CommandRunner().run(List.of("/usr/bin/env"),
                Map.of(CommandRunner.CLEAN_AWS_ENV, "true", "AWS_ACCESS_KEY_ID", "wrong-account"), Duration.ofSeconds(5));
        assertEquals(0, result.exitCode());
        assertFalse(result.output().contains("AWS_ACCESS_KEY_ID="));
        assertFalse(result.output().contains(CommandRunner.CLEAN_AWS_ENV));
    }

    private Path executable(String name, String script) throws Exception {
        Path file = temp.resolve(name);
        Files.writeString(file, script);
        assertTrue(file.toFile().setExecutable(true));
        return file;
    }
}
