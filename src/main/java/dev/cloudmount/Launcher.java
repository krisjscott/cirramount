package dev.cloudmount;

public final class Launcher {
    private Launcher() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 1 && args[0].equals("--mount-enabled")) AutoMountMain.main(args);
        else CloudMountApp.main(args);
    }
}
