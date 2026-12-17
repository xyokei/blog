package app.liferecord.cli;

import picocli.CommandLine.Command;

/** {@code lr media ...}:媒体相关命令的父命令。 */
@Command(name = "media", mixinStandardHelpOptions = true, description = "Media commands",
        subcommands = {MediaUploadCommand.class})
public class MediaCommand {
}
