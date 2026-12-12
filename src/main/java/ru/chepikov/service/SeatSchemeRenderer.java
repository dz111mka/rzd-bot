package ru.chepikov.service;

import org.springframework.stereotype.Component;
import java.util.Set;

@Component
public class SeatSchemeRenderer {
    public String render(CarSeatService.Car car) {
        var first = car.first();
        boolean consistent = car.rows().stream().allMatch(row ->
                java.util.Objects.equals(first.type(), row.type()) && java.util.Objects.equals(first.scheme(), row.scheme())
                        && java.util.Objects.equals(first.carrier(), row.carrier())
                        && java.util.Objects.equals(first.schemeId(), row.schemeId())
                        && java.util.Objects.equals(first.twoStorey(), row.twoStorey())
                        && java.util.Objects.equals(first.serviceClass(), row.serviceClass()));
        boolean validNumbers = hasSupportedNumbers(car);
        Set<Integer> seats = validNumbers ? seatNumbers(car) : Set.of();
        StringBuilder out = new StringBuilder("Вагон ").append(car.number()).append(" · ")
                .append(safe(first.typeName())).append(" ").append(safe(first.serviceClass())).append(" · ")
                .append(safe(first.carrier())).append("\n");
        if (consistent && !Boolean.TRUE.equals(first.twoStorey()) && "ReservedSeat".equals(first.type())
                && validNumbers && validReservedSeats(car)) {
            out.append("\n<pre>БОК    ОСНОВНЫЕ\n");
            for (int compartment = 0; compartment < 9; compartment++) {
                if (compartment > 0) out.append("-------+-----------\n");
                int upperSide = 54 - 2 * compartment;
                int firstLower = 1 + 4 * compartment;
                out.append(row(upperSide, firstLower + 1, firstLower + 3, seats));
                out.append(row(upperSide - 1, firstLower, firstLower + 2, seats));
            }
            out.append("</pre>");
            appendLegend(out, car);
        } else if (consistent && !Boolean.TRUE.equals(first.twoStorey()) && "Compartment".equals(first.type())
                && validNumbers && validCompartments(car, 4, 36, true)) {
            out.append("\n<pre>КУПЕ\n");
            for (int i = 0; i < 9; i++) {
                if (i > 0) out.append("----------\n");
                int n = 1 + 4 * i;
                out.append(pair(n + 1, n + 3, seats)).append(pair(n, n + 2, seats));
            }
            out.append("</pre>");
            appendLegend(out, car);
        } else if (consistent && !Boolean.TRUE.equals(first.twoStorey()) && "Luxury".equals(first.type())
                && validNumbers && validCompartments(car, 2, 20, true)) {
            int compartments = "02Л".equals(first.scheme()) && "БЧ".equals(first.carrier())
                    || seats.stream().anyMatch(n -> n > 18) ? 10 : 9;
            out.append("\n<pre>СВ\n");
            for (int i = 0; i < compartments; i++) {
                if (i > 0) out.append("----------\n");
                out.append(pair(2 * i + 1, 2 * i + 2, seats));
            }
            out.append("</pre>");
            appendLegend(out, car);
            if (compartments == 9) out.append("\nВ отдельных вагонах СВ могут быть дополнительные места.");
        } else {
            out.append("\nТиповая схема не подходит к данным этого вагона.\nСвободные места:\n");
            java.util.Map<String, java.util.List<String>> compartments = new java.util.TreeMap<>((a, b) -> {
                try { return Integer.compare(Integer.parseInt(a), Integer.parseInt(b)); }
                catch (NumberFormatException e) { return a.compareTo(b); }
            });
            boolean complete = car.rows().stream().filter(row -> row.freePlaces() != null && !row.freePlaces().isBlank())
                    .allMatch(row -> row.compartments() != null && !row.compartments().isEmpty()
                            && row.compartments().stream().allMatch(c -> c.number() != null && c.places() != null));
            if (complete) {
                for (var row : car.rows()) {
                    if (row.freePlaces() == null || row.freePlaces().isBlank() || row.compartments() == null) continue;
                    for (var compartment : row.compartments()) {
                        compartments.computeIfAbsent(compartment.number(), ignored -> new java.util.ArrayList<>())
                                .add(safe(row.placeName()) + ": " + safe(compartment.places()));
                    }
                }
            }
            if (!compartments.isEmpty()) {
                compartments.forEach((number, places) -> out.append("Отсек ").append(safe(number)).append(": ")
                        .append(String.join("; ", places)).append("\n"));
            } else {
                for (var row : car.rows()) {
                    if (row.freePlaces() != null && !row.freePlaces().isBlank())
                        out.append(safe(row.placeName())).append(": ").append(safe(row.freePlaces())).append("\n");
                }
            }
            if (car.rows().stream().noneMatch(row -> row.freePlaces() != null && !row.freePlaces().isBlank())) out.append("Нет данных о свободных местах.\n");
        }
        return out.toString();
    }

    private void appendLegend(StringBuilder out, CarSeatService.Car car) {
        out.append("● — свободно; × — нет в списке свободных мест РЖД: место может быть занято, служебным или отсутствовать.\n");
        car.rows().stream().map(ru.chepikov.model.dto.carrier.CarPricingResponse.Car::freePlaces)
                .filter(value -> value != null && value.matches(".*[А-Яа-яA-Za-z].*"))
                .forEach(value -> out.append("Обозначения РЖД: ").append(safe(value)).append("\n"));
        car.rows().stream().filter(row -> ("InvalidsLower".equals(row.placeType()) || "InvalidsUpper".equals(row.placeType()))
                        && row.freePlaces() != null && !row.freePlaces().isBlank())
                .forEach(row -> out.append(safe(row.placeName())).append(": ").append(safe(row.freePlaces())).append("\n"));
        out.append("Типовая схема: фактическое расположение уточняйте на сайте РЖД.");
    }
    private boolean hasSupportedNumbers(CarSeatService.Car car) {
        return car.rows().stream().map(ru.chepikov.model.dto.carrier.CarPricingResponse.Car::freePlaces)
                .allMatch(value -> value == null || value.isBlank()
                        || value.trim().matches("\\d{1,2}[А-Яа-яA-Za-z]?(\\s*,\\s*\\d{1,2}[А-Яа-яA-Za-z]?)*"));
    }
    private boolean validReservedSeats(CarSeatService.Car car) {
        for (var row : car.rows()) {
            if (row.freePlaces() == null || row.freePlaces().isBlank()) continue;
            for (String token : row.freePlaces().split(",")) {
                int number = Integer.parseInt(token.trim().replaceAll("[^0-9]", ""));
                if (number < 1 || number > 54) return false;
                String expected = number <= 36 ? (number % 2 == 1 ? "Lower" : "Upper")
                        : (number % 2 == 1 ? "SideLower" : "SideUpper");
                if (row.placeType() != null && !expected.equals(row.placeType())) return false;
            }
        }
        return true;
    }
    private boolean validCompartments(CarSeatService.Car car, int perCompartment, int maxSeat, boolean suffixes) {
        for (var row : car.rows()) {
            String values = row.freePlaces();
            if (values == null || values.isBlank()) continue;
            String pattern = suffixes ? "\\d{1,2}[А-Яа-яA-Za-z]?" : "\\d{1,2}";
            java.util.Set<String> listed = new java.util.HashSet<>();
            for (String value : values.split(",")) {
                String token = value.trim();
                if (!token.matches(pattern)) return false;
                int number = Integer.parseInt(token.replaceAll("[^0-9]", ""));
                if (number < 1 || number > maxSeat || !listed.add(token)) return false;
                if (perCompartment == 4 && row.placeType() != null
                        && !(("Lower".equals(row.placeType()) || "InvalidsLower".equals(row.placeType())) && number % 2 == 1
                        || ("Upper".equals(row.placeType()) || "InvalidsUpper".equals(row.placeType())) && number % 2 == 0)) return false;
            }
            if (row.compartments() == null || row.compartments().isEmpty()) continue;
            java.util.Set<String> grouped = new java.util.HashSet<>();
            for (var compartment : row.compartments()) {
                if (compartment.number() == null || !compartment.number().matches("\\d+") || compartment.places() == null) return false;
                int group = Integer.parseInt(compartment.number());
                for (String value : compartment.places().split(",")) {
                    String token = value.trim();
                    if (!token.matches(pattern)) return false;
                    int number = Integer.parseInt(token.replaceAll("[^0-9]", ""));
                    if ((number - 1) / perCompartment + 1 != group || !grouped.add(token)) return false;
                }
            }
            if (!listed.equals(grouped)) return false;
        }
        return true;
    }
    private Set<Integer> seatNumbers(CarSeatService.Car car) {
        Set<Integer> seats = new java.util.TreeSet<>();
        for (var row : car.rows()) {
            if (row.freePlaces() == null || row.freePlaces().isBlank()) continue;
            for (String token : row.freePlaces().split(",")) seats.add(Integer.parseInt(token.trim().replaceAll("[^0-9]", "")));
        }
        return seats;
    }
    private String pair(int first, int second, Set<Integer> seats) {
        return "%s %s\n".formatted(cell(first, seats), cell(second, seats));
    }
    private String row(int side, int first, int second, Set<Integer> seats) {
        return "%s | %s %s\n".formatted(cell(side, seats), cell(first, seats), cell(second, seats));
    }
    private String cell(int number, Set<Integer> seats) {
        return seats.contains(number) ? "%2d ●".formatted(number) : "   ×";
    }
    private String safe(String text) {
        if (text == null) return "";
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
