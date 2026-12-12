package ru.chepikov.model.dto.carrier;

import com.fasterxml.jackson.annotation.JsonProperty;

public record CarPricingRequest(
        @JsonProperty("OriginCode") String originCode,
        @JsonProperty("DestinationCode") String destinationCode,
        @JsonProperty("Provider") String provider,
        @JsonProperty("DepartureDate") String departureDate,
        @JsonProperty("TrainNumber") String trainNumber,
        @JsonProperty("SpecialPlacesDemand") String specialPlacesDemand,
        @JsonProperty("OnlyFpkBranded") boolean onlyFpkBranded,
        @JsonProperty("HasPlacesForLargeFamily") boolean hasPlacesForLargeFamily,
        @JsonProperty("CarIssuingType") String carIssuingType) { }
