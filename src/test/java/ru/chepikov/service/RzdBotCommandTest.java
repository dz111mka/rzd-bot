package ru.chepikov.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.Update;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RzdBotCommandTest {
    private final RzdBot bot = mock(RzdBot.class, CALLS_REAL_METHODS);
    private final SubscriptionDialogService dialog = mock(SubscriptionDialogService.class);
    private final SubscriptionService subscriptions = mock(SubscriptionService.class);
    private final CarTypeService carTypes = mock(CarTypeService.class);

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(bot, "subscriptionDialogService", dialog);
        ReflectionTestUtils.setField(bot, "subscriptionService", subscriptions);
        ReflectionTestUtils.setField(bot, "carTypeService", carTypes);
        doNothing().when(bot).sendMessage(anyLong(), anyString());
        doNothing().when(bot).sendMessageWithKeyboard(anyLong(), anyString(), any());
    }

    @Test
    void commandsDispatchToTheirAdvertisedActions() {
        message("/subscribe");
        verify(dialog).start(123L, bot);
        verifyNoInteractions(carTypes, subscriptions);

        message("/unsubscribe");
        verify(subscriptions).findByUserId(123L);
        verify(bot).sendMessage(123L, "У вас нет активных подписок.");

        message("/car_types");
        verify(carTypes).findAll();
        message("/cancel");
        verify(dialog).cancel(123L, bot);
    }

    @Test
    void deletionUsesChatIdAndRefusesForeignOrStaleSubscription() {
        UUID id = UUID.randomUUID();
        when(subscriptions.deleteByIdAndUserId(id, 123L)).thenReturn(false);
        callback("REMOVE_SUB:" + id);
        verify(subscriptions).deleteByIdAndUserId(id, 123L);
        verify(subscriptions, never()).deleteById(any());
        verify(bot).sendMessage(123L, "Подписка не найдена. Используйте /unsubscribe ещё раз.");
    }

    @Test
    void deletionOfOwnSubscriptionRefreshesList() {
        UUID id = UUID.randomUUID();
        when(subscriptions.deleteByIdAndUserId(id, 123L)).thenReturn(true);
        when(subscriptions.findByUserId(123L)).thenReturn(List.of());
        callback("REMOVE_SUB:" + id);
        verify(subscriptions).deleteByIdAndUserId(id, 123L);
        verify(subscriptions).findByUserId(123L);
    }

    @Test
    void invalidDeletionCallbackDoesNotDelete() {
        callback("REMOVE_SUB:not-a-uuid");
        verifyNoInteractions(subscriptions);
        verify(bot).sendMessage(123L, "Не удалось определить подписку. Используйте /unsubscribe ещё раз.");
    }

    private void message(String text) {
        Update update = mock(Update.class);
        Message message = mock(Message.class);
        when(update.hasMessage()).thenReturn(true);
        when(update.getMessage()).thenReturn(message);
        when(message.hasText()).thenReturn(true);
        when(message.getText()).thenReturn(text);
        when(message.getChatId()).thenReturn(123L);
        bot.onUpdateReceived(update);
    }

    private void callback(String data) {
        Update update = mock(Update.class);
        CallbackQuery callback = mock(CallbackQuery.class);
        Message message = mock(Message.class);
        when(update.hasCallbackQuery()).thenReturn(true);
        when(update.getCallbackQuery()).thenReturn(callback);
        when(callback.getMessage()).thenReturn(message);
        when(callback.getData()).thenReturn(data);
        when(message.getChatId()).thenReturn(123L);
        bot.onUpdateReceived(update);
    }
}
