package ru.chepikov.service;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.stereotype.Service;
import ru.chepikov.feign.RZDApiClient;

import java.time.LocalDate;

@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class TrainApiService {

    RZDApiClient rzdApiClient;

    public String getTrainPrices(Integer origin, Integer destination, LocalDate departureDate) {
        return rzdApiClient.getPrices(origin, destination, departureDate);
    }
}