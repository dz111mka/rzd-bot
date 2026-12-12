package ru.chepikov.feign;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import ru.chepikov.config.FeignConfiguration;
import ru.chepikov.model.dto.carrier.CarPricingRequest;
import ru.chepikov.model.dto.carrier.CarPricingResponse;

@FeignClient(name = "rzdCarPricing", url = "https://ticket.rzd.ru", configuration = FeignConfiguration.class)
public interface CarPricingClient {

    @PostMapping("/apib2b/p/Railway/V1/Search/CarPricing")
    CarPricingResponse getCars(@RequestParam("service_provider") String serviceProvider,
                               @RequestParam("isBonusPurchase") boolean bonusPurchase,
                               @RequestBody CarPricingRequest request);
}
