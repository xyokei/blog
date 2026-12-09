package app.liferecord.cli;

import picocli.CommandLine;
import picocli.CommandLine.Command;

/**
 * Publish_CLI 根命令。子命令(media upload、publish、media verify、check)在后续任务中添加。
 */
@Command(
        name = "lr",
        mixinStandardHelpOptions = true,
        description = "Life record site publish CLI")
public class Lr implements Runnable {

    @Override
    public void run() {
        new CommandLine(this).usage(System.out);
    }

    public static void main(String[] args) {
        System.exit(new CommandLine(new Lr()).execute(args));
    }
}
