package dev.cloudmount.storage;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.cloudmount.config.AppPaths;
import dev.cloudmount.config.ConfigSecurity;
import dev.cloudmount.config.PrivateFiles;
import dev.cloudmount.rclone.CommandRunner;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Uses the AWS CLI's browser login and its refreshable profile; no AWS password enters CirraMount. */
public final class AwsS3SignIn {
    private static final Pattern VERSION = Pattern.compile("aws-cli/(\\d+)\\.(\\d+)\\.(\\d+)");
    private static final Pattern REGION = Pattern.compile("[a-z0-9-]{3,40}");
    private static final Pattern PROFILE = Pattern.compile("cirramount-[0-9a-f]{12}");
    private final String aws;
    private final CommandRunner runner;
    private final ObjectMapper json = new ObjectMapper();
    private static final Map<String, String> CLEAN_ENV = Map.of(CommandRunner.CLEAN_AWS_ENV, "true");

    public AwsS3SignIn() {
        this("aws", new CommandRunner());
    }

    public AwsS3SignIn(String aws, CommandRunner runner) {
        this.aws = aws;
        this.runner = runner;
    }

    public Session signIn(String region) throws Exception {
        if (!REGION.matcher(region).matches()) throw new IllegalArgumentException("Enter a valid AWS Region, such as us-east-1.");
        String profile = "cirramount-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        return signIn(profile, region);
    }

    public Session signIn(String profile, String region) throws Exception {
        login(profile, region);
        return new Session(profile, region, listBuckets(profile, region));
    }

    public void refresh(Profile profile) throws Exception {
        login(profile.name(), profile.region());
    }

    private void login(String profile, String region) throws Exception {
        if (!PROFILE.matcher(profile).matches() || !REGION.matcher(region).matches())
            throw new IllegalArgumentException("Invalid CirraMount AWS profile or Region.");
        CommandRunner.Result version;
        try {
            version = runner.run(List.of(aws, "--version"), CLEAN_ENV, Duration.ofSeconds(5));
        } catch (IOException e) {
            throw new IOException("AWS browser sign-in needs AWS CLI v2.32 or newer installed on this computer.", e);
        }
        Matcher match = VERSION.matcher(version.output());
        if (version.exitCode() != 0 || !match.find() || Integer.parseInt(match.group(1)) != 2
                || Integer.parseInt(match.group(2)) < 32)
            throw new IOException("AWS browser sign-in needs AWS CLI v2.32 or newer installed on this computer.");
        var login = runner.run(List.of(aws, "login", "--profile", profile, "--region", region, "--no-cli-pager"),
                CLEAN_ENV, Duration.ofMinutes(5));
        if (login.exitCode() != 0)
            throw new IOException("AWS sign-in did not complete. Check browser sign-in and SignInLocalDevelopmentAccess, then retry.");
    }

    public List<Bucket> listBuckets(String profile, String region) throws Exception {
        var result = runner.run(List.of(aws, "s3api", "list-buckets", "--profile", profile, "--region", region,
                "--output", "json", "--no-cli-pager"), CLEAN_ENV, Duration.ofSeconds(45));
        if (result.exitCode() != 0)
            throw new IOException("Could not list S3 buckets. This AWS identity needs s3:ListAllMyBuckets permission.");
        JsonNode root = json.readTree(result.output());
        if (!root.path("Buckets").isArray()) throw new IOException("AWS did not return a bucket list.");
        var buckets = new ArrayList<Bucket>();
        for (JsonNode item : root.path("Buckets")) {
            String name = item.path("Name").asText("");
            if (name.isBlank()) continue;
            String bucketRegion = item.path("BucketRegion").asText("");
            if (!REGION.matcher(bucketRegion).matches()) bucketRegion = region;
            buckets.add(new Bucket(name, bucketRegion));
        }
        return List.copyOf(buckets);
    }

    public void verifyBucket(String rclone, Session session, Bucket bucket, AppPaths staging) throws Exception {
        PrivateFiles.directory(staging.configDir());
        Path candidate = Files.createTempFile(staging.configDir(), ".aws-s3-", ".conf");
        try {
            PrivateFiles.write(candidate, config(session.profile(), bucket.region()));
            var result = runner.run(List.of(rclone, "lsf", "cloudmount:" + bucket.name(), "--dirs-only", "--max-depth", "1",
                    "--config", candidate.toString(), "--contimeout", "10s", "--timeout", "20s", "--retries", "1"),
                    CLEAN_ENV, Duration.ofSeconds(40));
            if (result.exitCode() != 0)
                throw new IOException("Cannot read this S3 bucket. Check its Region and s3:ListBucket permission.");
        } finally {
            Files.deleteIfExists(candidate);
        }
    }

    public void saveConnection(AppPaths paths, Session session, Bucket bucket) throws IOException {
        PrivateFiles.write(paths.credentials(), config(session.profile(), bucket.region()));
    }

    public CloudAccount connect(AccountStore accounts, String name, Session session, Bucket bucket, String rclone) throws Exception {
        new CloudAccount(UUID.randomUUID().toString(), name, Provider.S3, bucket.name());
        verifyBucket(rclone, session, bucket, accounts.root());
        CloudAccount created = accounts.add(name, Provider.S3, bucket.name());
        try {
            saveConnection(accounts.paths(created), session, bucket);
        } catch (IOException e) {
            try {
                accounts.removeWithLocalData(created);
            } catch (IOException cleanup) {
                e.addSuppressed(cleanup);
            }
            throw e;
        }
        return created;
    }

    public static Optional<Profile> savedProfile(AppPaths paths) throws IOException {
        if (!Files.exists(paths.credentials())) return Optional.empty();
        String profile = "", region = "";
        boolean awsLogin = false;
        for (String line : ConfigSecurity.read(paths).lines().toList()) {
            String[] pair = line.split("=", 2);
            if (pair.length != 2) continue;
            switch (pair[0].strip()) {
                case "cloudmount_aws_login" -> awsLogin = pair[1].strip().equals("true");
                case "profile" -> profile = pair[1].strip();
                case "region" -> region = pair[1].strip();
                default -> { }
            }
        }
        return awsLogin && PROFILE.matcher(profile).matches() && REGION.matcher(region).matches()
                ? Optional.of(new Profile(profile, region)) : Optional.empty();
    }

    public static Map<String, String> commandEnvironment(AppPaths paths) throws IOException {
        return savedProfile(paths).isPresent() ? CLEAN_ENV : Map.of();
    }

    private static String config(String profile, String region) {
        return "[cloudmount]\ntype = s3\nprovider = AWS\nenv_auth = true\nprofile = " + profile
                + "\nregion = " + region + "\ncloudmount_aws_login = true\ncloudmount_cache_id = " + UUID.randomUUID() + "\n";
    }

    public record Profile(String name, String region) {
    }

    public record Session(String profile, String region, List<Bucket> buckets) {
    }

    public record Bucket(String name, String region) {
        @Override
        public String toString() {
            return name + " · " + region;
        }
    }
}
