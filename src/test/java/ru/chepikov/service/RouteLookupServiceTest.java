package ru.chepikov.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import ru.chepikov.model.Station;
import ru.chepikov.model.TrainSubscription;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class RouteLookupServiceTest {
    @Test
    void loadsAndFormatsCurrentRouteForSubscription() throws Exception {
        StationService stations = mock(StationService.class);
        TrainApiService api = mock(TrainApiService.class);
        RzdTicketLinkService links = mock(RzdTicketLinkService.class);
        Station origin = new Station();
        origin.setId(1);
        Station destination = new Station();
        destination.setId(2);
        LocalDate date = LocalDate.of(2027, 1, 15);
        TrainSubscription subscription = new TrainSubscription();
        subscription.setOriginStation("Origin");
        subscription.setDestinationStation("Destination");
        subscription.setDepartureDate(date);
        when(stations.findByName("Origin")).thenReturn(origin);
        when(stations.findByName("Destination")).thenReturn(destination);
        when(api.getTrainPrices(1, 2, date)).thenReturn("{\"Trains\":[],\"OriginStationName\":\"Origin\",\"DestinationStationName\":\"Destination\"}");

        RouteLookupService service = new RouteLookupService(stations, api, new ObjectMapper(), links);
        RouteLookupService.Result result = service.lookup(subscription);

        assertThat(result.route().getDate()).isEqualTo(date);
        assertThat(service.format(result)).contains("2027-01-15", "Origin", "Destination", "Найдено поездов: 0");
        verify(api).getTrainPrices(1, 2, date);
    }
}
