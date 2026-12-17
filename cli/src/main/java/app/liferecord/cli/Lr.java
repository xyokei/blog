package app.liferecord.cli;

import picocli.CommandLine;
import picocli.CommandLine.Command;

/**
 * Publish_CLI 根命令。已有子命令:publish、media upload。
 * 后续添加:media verify、check。
 */
@Command(
        name = "lr",
        mixinStandardHelpOptions = true,
        description = "Life record site publish CLI",
        subcommands = {PublishCommand.class, MediaCommand.class})
public class Lr implements Runnable {

    @Override
    public void run() {
        new CommandLine(this).usage(System.out);
    }

    public static void main(String[] args) {
        System.exit(new CommandLine(new Lr()).execute(args));
    }
}
