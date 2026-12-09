package app.liferecord.core;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CoreSmokeTest {

    @Test
    void packageIsLoadable() {
        assertThat(CoreSmokeTest.class.getPackageName()).isEqualTo("app.liferecord.core");
    }
}
