package ru.chepikov.model.dto.carrier;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record CarPricingResponse(@JsonProperty("Cars") List<Car> cars) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Car(@JsonProperty("CarNumber") String number,
                      @JsonProperty("CarType") String type,
                      @JsonProperty("CarTypeName") String typeName,
                      @JsonProperty("CarSchemeName") String scheme,
                      @JsonProperty("RailwayCarSchemeId") Integer schemeId,
                      @JsonProperty("IsTwoStorey") Boolean twoStorey,
                      @JsonProperty("ServiceClass") String serviceClass,
                      @JsonProperty("Carrier") String carrier,
                      @JsonProperty("CarPlaceType") String placeType,
                      @JsonProperty("CarPlaceName") String placeName,
                      @JsonProperty("FreePlaces") String freePlaces,
                      @JsonProperty("PlaceQuantity") Integer placeQuantity,
                      @JsonProperty("FreePlacesByCompartments") List<Compartment> compartments,
                      @JsonProperty("MinPrice") java.math.BigDecimal minPrice,
                      @JsonProperty("MaxPrice") java.math.BigDecimal maxPrice) { }
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Compartment(@JsonProperty("CompartmentNumber") String number,
                              @JsonProperty("Places") String places) { }
}
