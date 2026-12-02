package it.lumontech.ctd.common;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HostGuardTest {

    private static AppProperties props(boolean allowPrivate) {
        return new AppProperties("http://x", null, null, null, null, null,
                new AppProperties.Channels(allowPrivate, Duration.ofSeconds(5), 10));
    }

    @Test
    void blocksInternalAddresses() {
        HostGuard guard = new HostGuard(props(false));
        assertThatThrownBy(() -> guard.checkUrl("http://127.0.0.1:8080/actuator")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> guard.checkUrl("http://10.0.0.5/")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> guard.checkUrl("http://169.254.169.254/latest/meta-data")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> guard.checkUrl("file:///etc/passwd")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> guard.checkHost("localhost")).isInstanceOf(BusinessException.class);
    }

    @Test
    void allowsPrivateWhenConfigured() {
        assertThatCode(() -> new HostGuard(props(true)).checkUrl("http://127.0.0.1/")).doesNotThrowAnyException();
    }
}
