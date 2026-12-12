package ru.chepikov.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ru.chepikov.feign.CarPricingClient;
import ru.chepikov.model.dto.carrier.CarPricingRequest;
import ru.chepikov.model.dto.carrier.CarPricingResponse;
import ru.chepikov.model.dto.train.TrainDto;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

@Service
@RequiredArgsConstructor
public class CarSeatService {
    private final CarPricingClient client;

    public List<Car> getCars(TrainDto train) {
        if (train.getOriginStationCode() == null || train.getDestinationStationCode() == null
                || train.getProvider() == null || train.getDepartureDateTime() == null) {
            throw new IllegalArgumentException("Недостаточно данных поезда для запроса вагонов");
        }
        CarPricingRequest request = new CarPricingRequest(train.getOriginStationCode(), train.getDestinationStationCode(),
                train.getProvider(), train.getDepartureDateTime().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME),
                train.getTrainNumber(), "StandardPlacesAndForDisabledPersons", false, false, "Passenger");

        CarPricingResponse response = client.getCars("B2B_RZD", false, request);

        if (response == null || response.cars() == null) {
            throw new IllegalStateException("Пустой ответ РЖД");
        }

        Map<String, List<CarPricingResponse.Car>> grouped = new LinkedHashMap<>();

        for (CarPricingResponse.Car row : response.cars()) {
            if (row.number() == null || row.number().isBlank()) {
                continue;
            }

            grouped.computeIfAbsent(row.number(), ignored -> new ArrayList<>()).add(row);
        }

        return grouped.entrySet().stream()
                .map(e -> new Car(e.getKey(), List.copyOf(e.getValue())))
                .toList();
    }

    public record Car(String number, List<CarPricingResponse.Car> rows) {

        public CarPricingResponse.Car first() {
            return rows.getFirst();
        }

        public boolean hasSimpleSeatNumbers() {
            return rows.stream()
                    .map(CarPricingResponse.Car::freePlaces)
                    .allMatch(value -> value == null || value.isBlank() || value.trim().matches("\\d{1,3}(\\s*,\\s*\\d{1,3})*"));
        }

        public int count() {
            return rows.stream().map(CarPricingResponse.Car::placeQuantity).filter(Objects::nonNull).mapToInt(Integer::intValue).sum();
        }

        public Set<Integer> seats() {
            Set<Integer> result = new TreeSet<>();
            for (var row : rows) {
                if (row.freePlaces() == null || row.freePlaces().isBlank()) {
                    continue;
                }
                for (String value : row.freePlaces().split(",")) {
                    String seat = value.trim();

                    if (!seat.matches("\\d{1,3}")) {
                        throw new IllegalArgumentException("Неизвестный формат номеров мест");
                    }

                    result.add(Integer.parseInt(seat));
                }
            }
            return result;
        }
    }
}
