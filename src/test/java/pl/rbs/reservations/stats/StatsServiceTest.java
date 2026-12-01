package pl.rbs.reservations.stats;

import org.junit.jupiter.api.Test;
import pl.rbs.reservations.common.TimeRange;
import pl.rbs.reservations.resource.domain.AvailabilityWindow;
import pl.rbs.reservations.resource.domain.Resource;
import pl.rbs.reservations.resource.infrastructure.ResourceRepository;
import pl.rbs.reservations.stats.StatsRepository.HeatmapCell;
import pl.rbs.reservations.stats.StatsService.Heatmap;
import pl.rbs.reservations.stats.StatsService.Summary;
import pl.rbs.reservations.stats.StatsService.Utilization;
import pl.rbs.reservations.testsupport.Fixtures;

import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static pl.rbs.reservations.testsupport.Fixtures.WARSAW;
import static pl.rbs.reservations.testsupport.Fixtures.warsaw;

class StatsServiceTest {

    private final StatsRepository repository = mock(StatsRepository.class);
    private final ResourceRepository resources = mock(ResourceRepository.class);
    private final StatsService service = new StatsService(repository, resources, Fixtures.properties());

    /** Tydzień pon. 7.12 – pon. 14.12.2026. */
    private final TimeRange week = new TimeRange(warsaw("2026-12-07T00:00"), warsaw("2026-12-14T00:00"));

    @Test
    void resourceWithoutWindowsIsAvailableAllDay() {
        assertThat(StatsService.availableMinutes(Fixtures.room("Sala"), week, WARSAW)).isEqualTo(7 * 24 * 60);
    }

    @Test
    void availableTimeFollowsWindows() {
        Resource room = workdays8to16();

        assertThat(StatsService.availableMinutes(room, week, WARSAW)).isEqualTo(5 * 8 * 60);
    }

    @Test
    void partialDaysAreClippedToRange() {
        Resource room = workdays8to16();
        TimeRange mondayAfternoon = new TimeRange(warsaw("2026-12-07T12:00"), warsaw("2026-12-07T20:00"));

        assertThat(StatsService.availableMinutes(room, mondayAfternoon, WARSAW)).isEqualTo(4 * 60);
    }

    @Test
    void utilizationIsReservedOverAvailableSortedDescending() {
        Resource busy = workdays8to16();
        Resource idle = Fixtures.room("Pusta");
        when(resources.findAll()).thenReturn(List.of(idle, busy));
        when(repository.reservedMinutes(any(), isNull())).thenReturn(Map.of(busy.getId(), 10L * 60));

        List<Utilization> result = service.utilization(week, null);

        assertThat(result).extracting(Utilization::resourceName).containsExactly(busy.getName(), "Pusta");
        assertThat(result.getFirst().reservedHours()).isEqualTo(10.0);
        assertThat(result.getFirst().availableHours()).isEqualTo(40.0);
        assertThat(result.getFirst().utilizationPercent()).isEqualTo(25.0);
        assertThat(result.get(1).utilizationPercent()).isZero();
    }

    @Test
    void inactiveResourcesAreSkipped() {
        Resource inactive = Fixtures.room("Stara");
        inactive.setActive(false);
        when(resources.findAll()).thenReturn(List.of(inactive));

        assertThat(service.utilization(week, null)).isEmpty();
    }

    @Test
    void heatmapBuildsDayHourMatrix() {
        Heatmap heatmap = Heatmap.of(List.of(new HeatmapCell(1, 10, 4), new HeatmapCell(7, 23, 1)));

        assertThat(heatmap.matrix()).hasDimensions(7, 24);
        assertThat(heatmap.matrix()[0][10]).isEqualTo(4);
        assertThat(heatmap.matrix()[6][23]).isEqualTo(1);
        assertThat(heatmap.total()).isEqualTo(5);
    }

    @Test
    void summaryComputesRates() {
        Summary summary = Summary.of(Map.of("APPROVED", 6L, "REJECTED", 2L, "CANCELLED", 2L), 42.456);

        assertThat(summary.total()).isEqualTo(10);
        assertThat(summary.rejectionRatePercent()).isEqualTo(25.0);
        assertThat(summary.cancellationRatePercent()).isEqualTo(20.0);
        assertThat(summary.averageDecisionMinutes()).isEqualTo(42.46);
    }

    @Test
    void noShowRateIsShareOfApprovedReservationsNobodyAttended() {
        Summary summary = Summary.of(Map.of("APPROVED", 9L, "NO_SHOW", 1L), null);

        assertThat(summary.noShowRatePercent()).isEqualTo(10.0);
    }

    @Test
    void emptySummaryHasZeroRates() {
        Summary summary = Summary.of(Map.of(), null);

        assertThat(summary.rejectionRatePercent()).isZero();
        assertThat(summary.cancellationRatePercent()).isZero();
        assertThat(summary.noShowRatePercent()).isZero();
        assertThat(summary.averageDecisionMinutes()).isNull();
    }

    @Test
    void tooLongRangeIsRejected() {
        TimeRange twoYears = new TimeRange(warsaw("2025-01-01T00:00"), warsaw("2027-01-01T00:00"));

        assertThatThrownBy(() -> service.summary(twoYears)).extracting("code").isEqualTo("INVALID_TIME_RANGE");
    }

    private static Resource workdays8to16() {
        Resource room = Fixtures.room("Robocza");
        room.replaceAvailabilityWindows(IntStream.rangeClosed(1, 5)
                .mapToObj(day -> new AvailabilityWindow(day, LocalTime.of(8, 0), LocalTime.of(16, 0)))
                .toList());
        return room;
    }
}
