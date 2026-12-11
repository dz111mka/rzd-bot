package ru.chepikov.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.stereotype.Service;
import ru.chepikov.model.Station;
import ru.chepikov.model.TrainSubscription;
import ru.chepikov.model.dto.route.RouteDto;

@Service
@RequiredArgsConstructor
@FieldDefaults(makeFinal = true, level = AccessLevel.PRIVATE)
public class RouteLookupService {

    StationService stationService;
    TrainApiService trainApiService;
    ObjectMapper objectMapper;
    RzdTicketLinkService ticketLinkService;

    public Result lookup(TrainSubscription subscription) throws JsonProcessingException {
        Station origin = stationService.findByName(subscription.getOriginStation());
        Station destination = stationService.findByName(subscription.getDestinationStation());
        String json = trainApiService.getTrainPrices(origin.getId(), destination.getId(), subscription.getDepartureDate());
        RouteDto route = objectMapper.readValue(json, RouteDto.class);
        route.setDate(subscription.getDepartureDate());
        return new Result(route, origin, destination);
    }

    public String format(Result result) {
        RouteDto route = result.route();
        return route.toFormattedString(train -> ticketLinkService.buildSearchResultsUrl(
                result.origin(), result.destination(), route.getDate(), train.getTrainNumber()));
    }

    public record Result(RouteDto route, Station origin, Station destination) { }
}
