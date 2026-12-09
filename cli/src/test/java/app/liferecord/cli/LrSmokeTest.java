package app.liferecord.cli;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import picocli.CommandLine;

class LrSmokeTest {

    @Test
    void helpExitsWithZero() {
        int exit = new CommandLine(new Lr()).execute("--help");
        assertThat(exit).isZero();
    }
}
