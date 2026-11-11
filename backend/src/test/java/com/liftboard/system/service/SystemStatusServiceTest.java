package com.liftboard.system.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.system.domain.SystemStatus;
import com.liftboard.system.repository.DatabaseProbe;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;

@ExtendWith(MockitoExtension.class)
class SystemStatusServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-11T09:30:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @Mock
    private DatabaseProbe databaseProbe;

    @Mock
    private ObjectProvider<BuildProperties> buildProperties;

    @Test
    void reportsTheBuildVersionAndCurrentTimeWhenTheDatabaseAnswers() {
        given(buildProperties.getIfAvailable()).willReturn(buildWithVersion("1.4.2"));
        given(databaseProbe.isReachable()).willReturn(true);

        SystemStatus status = new SystemStatusService(databaseProbe, CLOCK, buildProperties).check();

        assertThat(status).isEqualTo(new SystemStatus("1.4.2", NOW));
    }

    @Test
    void reportsTimeToTheMillisecond() {
        given(buildProperties.getIfAvailable()).willReturn(null);
        given(databaseProbe.isReachable()).willReturn(true);
        Clock precise = Clock.fixed(Instant.parse("2026-11-11T09:30:00.123456789Z"), ZoneOffset.UTC);

        SystemStatus status = new SystemStatusService(databaseProbe, precise, buildProperties).check();

        assertThat(status.checkedAt()).isEqualTo(Instant.parse("2026-11-11T09:30:00.123Z"));
    }

    @Test
    void fallsBackToDevWhenThereIsNoBuildMetadata() {
        given(buildProperties.getIfAvailable()).willReturn(null);
        given(databaseProbe.isReachable()).willReturn(true);

        SystemStatus status = new SystemStatusService(databaseProbe, CLOCK, buildProperties).check();

        assertThat(status.version()).isEqualTo("dev");
    }

    @Test
    void fallsBackToDevWhenBuildMetadataHasNoVersion() {
        given(buildProperties.getIfAvailable()).willReturn(new BuildProperties(new Properties()));
        given(databaseProbe.isReachable()).willReturn(true);

        SystemStatus status = new SystemStatusService(databaseProbe, CLOCK, buildProperties).check();

        assertThat(status.version()).isEqualTo("dev");
    }

    @Test
    void reportsServiceUnavailableWhenTheDatabaseDoesNotAnswer() {
        given(buildProperties.getIfAvailable()).willReturn(null);
        given(databaseProbe.isReachable()).willReturn(false);
        SystemStatusService service = new SystemStatusService(databaseProbe, CLOCK, buildProperties);

        assertThatThrownBy(service::check)
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertThat(ex.code()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE))
                .hasMessage("The service is temporarily unavailable.");
    }

    private static BuildProperties buildWithVersion(String version) {
        Properties properties = new Properties();
        properties.setProperty("version", version);
        return new BuildProperties(properties);
    }
}
