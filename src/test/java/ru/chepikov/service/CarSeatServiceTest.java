package ru.chepikov.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import feign.MethodMetadata;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.cloud.openfeign.support.SpringMvcContract;
import ru.chepikov.feign.CarPricingClient;
import ru.chepikov.model.dto.carrier.CarPricingRequest;
import ru.chepikov.model.dto.carrier.CarPricingResponse;
import ru.chepikov.model.dto.train.TrainDto;

import java.io.InputStream;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class CarSeatServiceTest {
    @Test
    void feignContractUsesPostAndQueryParameters() {
        MethodMetadata metadata = new SpringMvcContract().parseAndValidateMetadata(CarPricingClient.class).getFirst();
        assertThat(metadata.template().method()).isEqualTo("POST");
        assertThat(metadata.template().path()).isEqualTo("/apib2b/p/Railway/V1/Search/CarPricing");
        assertThat(metadata.template().queries()).containsKeys("service_provider", "isBonusPurchase");
        assertThat(metadata.bodyIndex()).isEqualTo(2);
    }
    @Test
    void groupsRealResponseByCarAndRendersVerifiedPlatzkart() throws Exception {
        InputStream stream = getClass().getResourceAsStream("/fixtures/car-pricing-083.json");
        assertThat(stream).isNotNull();
        CarPricingResponse response = new ObjectMapper().readValue(stream, CarPricingResponse.class);
        CarPricingClient client = mock(CarPricingClient.class);
        when(client.getCars(eq("B2B_RZD"), eq(false), any())).thenReturn(response);
        TrainDto train = new TrainDto();
        train.setTrainNumber("083А");
        train.setOriginStationCode("2004003");
        train.setDestinationStationCode("2100170");
        train.setDepartureDateTime(LocalDateTime.of(2026, 12, 31, 16, 10));
        train.setProvider("P1");

        List<CarSeatService.Car> cars = new CarSeatService(client).getCars(train);
        CarSeatService.Car car = cars.stream().filter(c -> c.number().equals("01")).findFirst().orElseThrow();
        assertThat(car.rows()).hasSize(4);
        assertThat(car.seats()).hasSize(36).contains(4, 29, 37, 38, 51, 52).doesNotContain(1, 53, 54);
        String scheme = new SeatSchemeRenderer().render(car);
        assertThat(scheme).contains("<pre>", "   × |    ×  4 ●", "   × |    ×    ×", "38 ● | 34 ● 36 ●", "37 ● | 33 ● 35 ●");
        ArgumentCaptor<CarPricingRequest> request = ArgumentCaptor.forClass(CarPricingRequest.class);
        verify(client).getCars(eq("B2B_RZD"), eq(false), request.capture());
        assertThat(request.getValue().originCode()).isEqualTo("2004003");
        assertThat(request.getValue().departureDate()).isEqualTo("2026-12-31T16:10:00");
        assertThat(new ObjectMapper().writeValueAsString(request.getValue()))
                .contains("\"OriginCode\":\"2004003\"", "\"Provider\":\"P1\"",
                        "\"OnlyFpkBranded\":false", "\"CarIssuingType\":\"Passenger\"");
    }

    @Test
    void verifiedCompartmentSchemeShowsUpperAndLowerPlaces() throws Exception {
        InputStream stream = getClass().getResourceAsStream("/fixtures/car-pricing-083.json");
        CarPricingResponse response = new ObjectMapper().readValue(stream, CarPricingResponse.class);
        List<CarPricingResponse.Car> rows = response.cars().stream().filter(c -> "06".equals(c.number())).toList();
        String result = new SeatSchemeRenderer().render(new CarSeatService.Car("06", rows));
        assertThat(result).contains("<pre>КУПЕ", " 6 ●  8 ●", " 9 ●    ×", "14 ● 16 ●", "   × 15 ●");
    }

    @Test
    void verifiedLuxurySchemePreservesLetterSuffixes() throws Exception {
        String json = """
                {
                	"Cars": [
                		{
                			"CarNumber": "11",
                			"CarType": "Luxury",
                			"CarTypeName": "СВ",
                			"CarSchemeName": "02Л",
                			"Carrier": "БЧ",
                			"IsTwoStorey": false,
                			"CarPlaceName": "Нижнее",
                			"FreePlaces": "12, 15Ж",
                			"PlaceQuantity": 2,
                			"FreePlacesByCompartments": [
                				{
                					"CompartmentNumber": "6",
                					"Places": "12"
                				},
                				{
                					"CompartmentNumber": "8",
                					"Places": "15Ж"
                				}
                			]
                		}
                	]
                }
                """;
        CarPricingResponse.Car row = new ObjectMapper().readValue(json, CarPricingResponse.class).cars().getFirst();
        CarSeatService.Car car = new CarSeatService.Car("11", List.of(row));
        assertThat(car.hasSimpleSeatNumbers()).isFalse();
        assertThat(car.count()).isEqualTo(2);
        assertThat(new SeatSchemeRenderer().render(car))
                .contains("<pre>СВ", "   × 12 ●", "15 ●    ×", "отсутствовать.\nОбозначения РЖД: 12, 15Ж");
    }

    @Test
    void otherCarriersAndSchemesUseIndicativeCompartmentLayout() throws Exception {
        InputStream stream = getClass().getResourceAsStream("/fixtures/car-pricing-083.json");
        CarPricingResponse response = new ObjectMapper().readValue(stream, CarPricingResponse.class);
        List<CarPricingResponse.Car> rows = response.cars().stream().filter(c -> "05".equals(c.number())).toList();
        assertThat(new SeatSchemeRenderer().render(new CarSeatService.Car("05", rows)))
                .contains("<pre>КУПЕ", " 6 ●  8 ●", "   ×  7 ●", "Типовая схема");
    }

    @Test
    void unavailableServiceSeatsDoNotAppearAsFree() throws Exception {
        String json = """
                {
                	"Cars": [
                		{
                			"CarNumber": "01",
                			"CarType": "ReservedSeat",
                			"Carrier": "ФПК",
                			"CarPlaceType": "SideUpper",
                			"FreePlaces": "52"
                		}
                	]
                }
                """;
        CarPricingResponse.Car row = new ObjectMapper().readValue(json, CarPricingResponse.class).cars().getFirst();
        assertThat(new SeatSchemeRenderer().render(new CarSeatService.Car("01", List.of(row))))
                .contains("   × |", "52 ●", "нет в списке свободных мест РЖД", "Типовая схема")
                .doesNotContain("53", "54");
    }

    @Test
    void unexpectedCompartmentNumberAndDoubleDeckFallBackToList() throws Exception {
        String json = """
                {
                	"Cars": [
                		{
                			"CarNumber": "01",
                			"CarType": "Compartment",
                			"CarPlaceType": "Lower",
                			"FreePlaces": "7",
                			"FreePlacesByCompartments": [
                				{
                					"CompartmentNumber": "3",
                					"Places": "7"
                				}
                			]
                		},
                		{
                			"CarNumber": "02",
                			"CarType": "Compartment",
                			"IsTwoStorey": true,
                			"FreePlaces": "7"
                		}
                	]
                }
                """;
        List<CarPricingResponse.Car> rows = new ObjectMapper().readValue(json, CarPricingResponse.class).cars();
        for (CarPricingResponse.Car row : rows) {
            assertThat(new SeatSchemeRenderer().render(new CarSeatService.Car(row.number(), List.of(row))))
                    .contains("Типовая схема не подходит", "7").doesNotContain("<pre>");
        }
    }

    @Test
    void genericLuxurySupportsNormalEighteenPlaceLayout() throws Exception {
        String json = """
                {
                	"Cars": [
                		{
                			"CarNumber": "11",
                			"CarType": "Luxury",
                			"Carrier": "ФПК",
                			"FreePlaces": "1, 18"
                		}
                	]
                }
                """;
        CarPricingResponse.Car row = new ObjectMapper().readValue(json, CarPricingResponse.class).cars().getFirst();
        assertThat(new SeatSchemeRenderer().render(new CarSeatService.Car("11", List.of(row))))
                .contains("<pre>СВ", " 1 ●    ×", "   × 18 ●", "могут быть дополнительные места")
                .doesNotContain("19", "20");
    }

    @Test
    void specialAccessibilityPlacesAreShownAndTheirRestrictionsPreserved() throws Exception {
        String json = """
                {
                	"Cars": [
                		{
                			"CarNumber": "06",
                			"CarType": "Compartment",
                			"CarTypeName": "КУПЕ",
                			"CarSchemeName": "69К",
                			"Carrier": "БЧ",
                			"ServiceClass": "2К",
                			"IsTwoStorey": false,
                			"CarPlaceType": "InvalidsLower",
                			"CarPlaceName": "Для инвалидов, нижнее",
                			"FreePlaces": "25",
                			"FreePlacesByCompartments": [
                				{
                					"CompartmentNumber": "7",
                					"Places": "25"
                				}
                			]
                		},
                		{
                			"CarNumber": "06",
                			"CarType": "Compartment",
                			"CarTypeName": "КУПЕ",
                			"CarSchemeName": "69К",
                			"Carrier": "БЧ",
                			"ServiceClass": "2К",
                			"IsTwoStorey": false,
                			"CarPlaceType": "InvalidsUpper",
                			"CarPlaceName": "Для сопровождающих, верхнее",
                			"FreePlaces": "26",
                			"FreePlacesByCompartments": [
                				{
                					"CompartmentNumber": "7",
                					"Places": "26"
                				}
                			]
                		}
                	]
                }
                """;
        List<CarPricingResponse.Car> rows = new ObjectMapper().readValue(json, CarPricingResponse.class).cars();
        assertThat(new SeatSchemeRenderer().render(new CarSeatService.Car("06", rows)))
                .contains("<pre>КУПЕ", "26 ●    ×", "25 ●    ×",
                        "отсутствовать.\nДля инвалидов, нижнее: 25", "Для сопровождающих, верхнее: 26")
                .doesNotContain("Типовая схема не подходит", "27", "28", "36");
    }

    @Test
    void noisyLastCompartmentAndSidePlacesRemainOnReservedSeatScheme() throws Exception {
        String json = """
                {
                	"Cars": [
                		{
                			"CarNumber": "09",
                			"CarType": "ReservedSeat",
                			"CarTypeName": "ПЛАЦ",
                			"Carrier": "БЧ",
                			"CarPlaceType": "SideUpperWithHigherLevelOfNoise",
                			"CarPlaceName": "Боковое верхнее у туалета",
                			"FreePlaces": "38"
                		},
                		{
                			"CarNumber": "09",
                			"CarType": "ReservedSeat",
                			"CarTypeName": "ПЛАЦ",
                			"Carrier": "БЧ",
                			"CarPlaceType": "LastCompartmentUpperWithHigherLevelOfNoise",
                			"CarPlaceName": "Последнее купе (отсек), верхнее ",
                			"FreePlaces": "36"
                		}
                	]
                }
                """;
        List<CarPricingResponse.Car> rows = new ObjectMapper().readValue(json, CarPricingResponse.class).cars();
        assertThat(new SeatSchemeRenderer().render(new CarSeatService.Car("09", rows)))
                .contains("<pre>БОК", "38 ● |    × 36 ●", "Боковое верхнее у туалета: 38",
                        "Последнее купе (отсек), верхнее: 36")
                .doesNotContain("Типовая схема не подходит");
    }

    @Test
    void lastCompartmentCategoryDoesNotOverrideIncompatibleNumbers() throws Exception {
        String json = """
                {
                	"Cars": [
                		{
                			"CarNumber": "09",
                			"CarType": "ReservedSeat",
                			"CarPlaceType": "LastCompartmentUpperWithHigherLevelOfNoise",
                			"CarPlaceName": "Последнее купе (отсек), верхнее ",
                			"FreePlaces": "12"
                		}
                	]
                }
                """;
        CarPricingResponse.Car row = new ObjectMapper().readValue(json, CarPricingResponse.class).cars().getFirst();
        assertThat(new SeatSchemeRenderer().render(new CarSeatService.Car("09", List.of(row))))
                .contains("Типовая схема не подходит", "12").doesNotContain("<pre>");
    }

    @Test
    void normalAndLastCompartmentCategoriesCanShareScheme() throws Exception {
        String json = """
                {
                	"Cars": [
                		{
                			"CarNumber": "10",
                			"CarType": "ReservedSeat",
                			"CarPlaceType": "SideUpper",
                			"CarPlaceName": "Боковое верхнее",
                			"FreePlaces": "38, 40"
                		},
                		{
                			"CarNumber": "10",
                			"CarType": "ReservedSeat",
                			"CarPlaceType": "LastCompartmentUpperWithHigherLevelOfNoise",
                			"CarPlaceName": "Последнее купе (отсек), верхнее ",
                			"FreePlaces": "36"
                		}
                	]
                }
                """;
        List<CarPricingResponse.Car> rows = new ObjectMapper().readValue(json, CarPricingResponse.class).cars();
        assertThat(new SeatSchemeRenderer().render(new CarSeatService.Car("10", rows)))
                .contains("<pre>БОК", "40 ● |", "38 ● |    × 36 ●", "Последнее купе (отсек), верхнее: 36");
    }
}
