package ru.chepikov.service;

import lombok.AccessLevel;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.telegram.telegrambots.bots.TelegramLongPollingBot;
import org.telegram.telegrambots.meta.api.methods.commands.SetMyCommands;
import org.telegram.telegrambots.meta.api.methods.AnswerCallbackQuery;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.commands.BotCommand;
import org.telegram.telegrambots.meta.api.objects.commands.scope.BotCommandScopeDefault;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import ru.chepikov.config.BotConfig;
import ru.chepikov.model.TrainSubscription;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.nio.charset.StandardCharsets;
import ru.chepikov.model.dto.train.TrainDto;

@Slf4j
@Service
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class RzdBot extends TelegramLongPollingBot implements BotMessageSender {

    private static final String START =  "/start";
    private static final String SUBSCRIBE =  "/subscribe";
    private static final String STATUS =  "/status";
    private static final String UNSUBSCRIBE =  "/unsubscribe";
    private static final String CAR_TYPES =  "/car_types";
    private static final String CANCEL =  "/cancel";

    BotConfig botConfig;
    CarTypeService carTypeService;
    SubscriptionService subscriptionService;
    SubscriptionDialogService subscriptionDialogService;
    RouteLookupService routeLookupService;
    CarSeatService carSeatService;
    SeatSchemeRenderer seatSchemeRenderer;
    ThreadPoolTaskExecutor subscriptionCheckExecutor;

    public RzdBot(BotConfig botConfig,
                  CarTypeService carTypeService,
                  SubscriptionService subscriptionService,
                  SubscriptionDialogService subscriptionDialogService,
                  RouteLookupService routeLookupService,
                  CarSeatService carSeatService,
                  SeatSchemeRenderer seatSchemeRenderer,
                  @Qualifier("subscriptionCheckExecutor") ThreadPoolTaskExecutor subscriptionCheckExecutor) {
        this.botConfig = botConfig;
        this.carTypeService = carTypeService;
        this.subscriptionService = subscriptionService;
        this.subscriptionDialogService = subscriptionDialogService;
        this.routeLookupService = routeLookupService;
        this.carSeatService = carSeatService;
        this.seatSchemeRenderer = seatSchemeRenderer;
        this.subscriptionCheckExecutor = subscriptionCheckExecutor;

        registerCommands();
    }

    @Override
    public void onUpdateReceived(Update update) {
        if (update.hasMessage() && update.getMessage().hasText()) {
            handleMessage(update.getMessage().getText(), update.getMessage().getChatId());
        }
        if (update.hasCallbackQuery()) {
            handleCallback(update.getCallbackQuery());
        }
    }

    private void registerCommands() {
        List<BotCommand> commands = List.of(
                new BotCommand(START, "Начальное сообщение"),
                new BotCommand(SUBSCRIBE, "Подписаться на маршрут"),
                new BotCommand(STATUS, "Актуальные данные по подписке"),
                new BotCommand(UNSUBSCRIBE, "Отписаться от маршрута"),
                new BotCommand(CAR_TYPES, "Информация о типах вагонов"),
                new BotCommand(CANCEL, "Отменить операцию")
        );

        try {
            execute(new SetMyCommands(commands, new BotCommandScopeDefault(), null));
        } catch (TelegramApiException e) {
            log.error("Ошибка при настройке команд бота: {}", e.getMessage());
        }
    }

    private void handleMessage(String text, long chatId) {
        switch (text) {
            case START -> sendMessage(chatId, "Привет! Я бот для отслеживания билетов РЖД.");
            case SUBSCRIBE -> subscriptionDialogService.start(chatId, this);
            case STATUS -> showStatusChoices(chatId);
            case UNSUBSCRIBE -> showSubscriptions(chatId);
            case CAR_TYPES -> showCarTypes(chatId);
            case CANCEL -> subscriptionDialogService.cancel(chatId, this);
            default -> subscriptionDialogService.handleUserInput(chatId, text, this);
        }
    }

    private void handleCallback(CallbackQuery callback) {
        String data = callback.getData();
        long chatId = callback.getMessage().getChatId();

        if (subscriptionDialogService.handleCallback(chatId, data, this)) {
            return;
        }

        if (data.startsWith("V|") || data.startsWith("W|")) {
            try {
                execute(AnswerCallbackQuery.builder().callbackQueryId(callback.getId()).build());
            } catch (TelegramApiException e) {
                log.warn("Не удалось подтвердить выбор: {}", e.getMessage());
            }
            handleSeatChoice(chatId, data);
            return;
        }

        if (data.startsWith("STATUS_SUB:")) {
            try {
                execute(AnswerCallbackQuery.builder().callbackQueryId(callback.getId()).build());
            } catch (TelegramApiException e) {
                log.warn("Не удалось подтвердить выбор подписки: {}", e.getMessage());
            }
            showCurrentStatus(chatId, data.substring("STATUS_SUB:".length()));
            return;
        }

        if (data.startsWith("REMOVE_SUB:")) {
            try {
                UUID subscriptionId = UUID.fromString(data.substring("REMOVE_SUB:".length()));
                if (subscriptionService.deleteByIdAndUserId(subscriptionId, chatId)) {
                    showSubscriptions(chatId);
                } else {
                    sendMessage(chatId, "Подписка не найдена. Используйте /unsubscribe ещё раз.");
                }
            } catch (IllegalArgumentException e) {
                sendMessage(chatId, "Не удалось определить подписку. Используйте /unsubscribe ещё раз.");
            }
        }
    }

    private void showCarTypes(long chatId) {
        carTypeService.findAll().forEach(carType -> sendMessage(chatId, carType.toString()));
    }

    private void showStatusChoices(long chatId) {
        List<TrainSubscription> subscriptions = subscriptionService.findByUserId(chatId);
        if (subscriptions.isEmpty()) {
            sendMessage(chatId, "У вас нет активных подписок. Создайте её командой /subscribe.");
            return;
        }
        if (subscriptions.size() == 1) {
            requestCurrentStatus(chatId, subscriptions.getFirst());
            return;
        }
        InlineKeyboardMarkup keyboard = new InlineKeyboardMarkup();
        List<List<InlineKeyboardButton>> rows = new ArrayList<>();
        for (TrainSubscription sub : subscriptions) {
            rows.add(List.of(InlineKeyboardButton.builder()
                    .text("%s | %s → %s".formatted(sub.getDepartureDate(), sub.getOriginStation(), sub.getDestinationStation()))
                    .callbackData("STATUS_SUB:" + sub.getId()).build()));
        }
        keyboard.setKeyboard(rows);
        sendMessageWithKeyboard(chatId, "Выберите подписку для проверки:", keyboard);
    }

    private void showCurrentStatus(long chatId, String id) {
        final UUID subscriptionId;
        try {
            subscriptionId = UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            sendMessage(chatId, "Не удалось определить подписку. Используйте /status ещё раз.");
            return;
        }
        subscriptionService.findByUserId(chatId).stream()
                .filter(sub -> subscriptionId.equals(sub.getId()))
                .findFirst()
                .ifPresentOrElse(sub -> requestCurrentStatus(chatId, sub),
                        () -> sendMessage(chatId, "Подписка не найдена. Используйте /status ещё раз."));
    }

    private void requestCurrentStatus(long chatId, TrainSubscription subscription) {
        sendMessage(chatId, "Проверяю актуальные данные РЖД…");
        try {
            subscriptionCheckExecutor.execute(() -> {
                try {
                    sendRouteSummary(subscription, routeLookupService.lookup(subscription));
                } catch (Exception e) {
                    log.warn("Не удалось проверить подписку {}: {}", subscription.getId(), e.getMessage());
                    sendMessage(chatId, "Не удалось получить данные РЖД. Попробуйте ещё раз позже.");
                }
            });
        } catch (RuntimeException e) {
            log.warn("Не удалось запустить проверку подписки {}: {}", subscription.getId(), e.getMessage());
            sendMessage(chatId, "Сейчас слишком много запросов. Попробуйте ещё раз позже.");
        }
    }

    public void sendRouteSummary(TrainSubscription subscription, RouteLookupService.Result result) {
        InlineKeyboardMarkup keyboard = new InlineKeyboardMarkup();
        List<List<InlineKeyboardButton>> rows = new ArrayList<>();
        if (result.route().getTrainList() != null) {
            for (TrainDto train : result.route().getTrainList()) {
                String number = train.getTrainNumber();
                if (number == null || number.isBlank() || number.contains("|")) continue;
                String data = "V|" + subscription.getId() + "|" + number;
                if (data.getBytes(StandardCharsets.UTF_8).length <= 64 && rows.size() < 50) {
                    rows.add(List.of(InlineKeyboardButton.builder().text("🚃 Места в поезде " + number).callbackData(data).build()));
                }
            }
        }
        keyboard.setKeyboard(rows);
        sendHtmlWithKeyboard(subscription.getUserId(), routeLookupService.format(result), rows.isEmpty() ? null : keyboard);
    }

    private void handleSeatChoice(long chatId, String data) {
        String[] parts = data.split("\\|", -1);
        if ((parts.length != 3 && parts.length != 4) || ("W".equals(parts[0]) != (parts.length == 4))) {
            sendMessage(chatId, "Не удалось прочитать выбор. Откройте /status ещё раз.");
            return;
        }
        final UUID id;
        try { id = UUID.fromString(parts[1]); }
        catch (IllegalArgumentException e) {
            sendMessage(chatId, "Подписка не найдена. Откройте /status ещё раз.");
            return;
        }
        var subscription = subscriptionService.findByUserId(chatId).stream().filter(s -> id.equals(s.getId())).findFirst();
        if (subscription.isEmpty()) {
            sendMessage(chatId, "Подписка не найдена. Откройте /status ещё раз.");
            return;
        }
        sendMessage(chatId, "Получаю актуальные данные РЖД…");
        try {
            subscriptionCheckExecutor.execute(() -> loadSeatChoice(chatId, subscription.get(), parts));
        } catch (RuntimeException e) {
            log.warn("Не удалось запустить загрузку мест: {}", e.getMessage());
            sendMessage(chatId, "Сейчас слишком много запросов. Попробуйте ещё раз позже.");
        }
    }

    private void loadSeatChoice(long chatId, TrainSubscription subscription, String[] parts) {
        try {
            var result = routeLookupService.lookup(subscription);
            List<TrainDto> trains = result.route().getTrainList() == null ? List.of() : result.route().getTrainList().stream()
                    .filter(t -> parts[2].equals(t.getTrainNumber())).toList();
            if (trains.size() != 1) {
                sendMessage(chatId, "Поезд не найден или неоднозначен. Обновите данные через /status.");
                return;
            }
            List<CarSeatService.Car> cars = carSeatService.getCars(trains.getFirst());
            if (parts.length == 3) {
                showCars(chatId, subscription, parts[2], cars);
            } else {
                var car = cars.stream().filter(c -> parts[3].equals(c.number())).findFirst();
                if (car.isEmpty()) {
                    sendMessage(chatId, "Вагон больше не найден. Обновите список вагонов.");
                    return;
                }
                InlineKeyboardMarkup keyboard = new InlineKeyboardMarkup();
                keyboard.setKeyboard(List.of(List.of(
                        InlineKeyboardButton.builder().text("🔄 Обновить").callbackData(String.join("|", parts)).build(),
                        InlineKeyboardButton.builder().text("🚃 Другой вагон").callbackData("V|" + subscription.getId() + "|" + parts[2]).build())));
                sendHtmlWithKeyboard(chatId, seatSchemeRenderer.render(car.get()), keyboard);
            }
        } catch (Exception e) {
            log.warn("Не удалось получить места по подписке {}: {}", subscription.getId(), e.getMessage());
            sendMessage(chatId, "Не удалось получить актуальные места РЖД. Попробуйте ещё раз позже.");
        }
    }

    private void showCars(long chatId, TrainSubscription subscription, String train, List<CarSeatService.Car> cars) {
        List<List<InlineKeyboardButton>> rows = new ArrayList<>();
        for (var car : cars) {
            String data = "W|" + subscription.getId() + "|" + train + "|" + car.number();
            if (car.number().contains("|") || data.getBytes(StandardCharsets.UTF_8).length > 64 || rows.size() >= 50) continue;
            rows.add(List.of(InlineKeyboardButton.builder().text("Вагон " + car.number() + " · " + car.first().typeName() + " · " + car.count() + " мест")
                    .callbackData(data).build()));
        }
        if (rows.isEmpty()) {
            sendMessage(chatId, "РЖД не вернули доступные вагоны для этого поезда.");
            return;
        }
        InlineKeyboardMarkup keyboard = new InlineKeyboardMarkup();
        keyboard.setKeyboard(rows);
        sendMessageWithKeyboard(chatId, "Поезд " + train + ": выберите вагон. Данные проверяются заново при открытии.", keyboard);
    }

    private void sendHtmlWithKeyboard(long chatId, String text, InlineKeyboardMarkup keyboard) {
        try {
            execute(SendMessage.builder().chatId(chatId).text(text).parseMode("HTML")
                    .disableWebPagePreview(true).replyMarkup(keyboard).build());
        } catch (TelegramApiException e) {
            log.warn("Не удалось отправить сообщение: {}", e.getMessage());
        }
    }

    private void showSubscriptions(long chatId) {
        List<TrainSubscription> subscriptions = subscriptionService.findByUserId(chatId);

        if (subscriptions.isEmpty()) {
            sendMessage(chatId, "У вас нет активных подписок.");
            return;
        }

        InlineKeyboardMarkup keyboard = new InlineKeyboardMarkup();
        List<List<InlineKeyboardButton>> rows = new ArrayList<>();

        for (TrainSubscription sub : subscriptions) {
            InlineKeyboardButton button = InlineKeyboardButton.builder()
                    .text(subInlineLabel(sub))
                    .callbackData("REMOVE_SUB:" + sub.getId())
                    .build();
            rows.add(List.of(button));
        }
        keyboard.setKeyboard(rows);

        sendMessageWithKeyboard(chatId, "Выберите подписку для удаления:", keyboard);
    }

    private String subInlineLabel(TrainSubscription sub) {
        return "Удалить %s | %s -> %s".formatted(
                sub.getDepartureDate(),
                sub.getOriginStation(),
                sub.getDestinationStation()
        );
    }

    @Override
    public void sendMessage(long chatId, String text) {
        try {
            execute(SendMessage.builder().chatId(chatId).text(text).build());
        } catch (TelegramApiException e) {
            log.warn("Не удалось отправить сообщение: {}", e.getMessage());
        }
    }

    @Override
    public void sendHtmlMessage(long chatId, String text) {
        try {
            execute(SendMessage.builder()
                    .chatId(chatId)
                    .text(text)
                    .parseMode("HTML")
                    .disableWebPagePreview(true)
                    .build());
        } catch (TelegramApiException e) {
            log.warn("Не удалось отправить сообщение: {}", e.getMessage());
        }
    }

    @Override
    public void sendMessageWithKeyboard(long chatId, String text, InlineKeyboardMarkup keyboard) {
        try {
            execute(SendMessage.builder().chatId(chatId).text(text).replyMarkup(keyboard).build());
        } catch (TelegramApiException e) {
            log.warn("Не удалось отправить сообщение: {}", e.getMessage());
        }
    }

    @Override
    public String getBotUsername() {
        return botConfig.getBotName();
    }

    @Override
    public String getBotToken() {
        return botConfig.getToken();
    }
}
