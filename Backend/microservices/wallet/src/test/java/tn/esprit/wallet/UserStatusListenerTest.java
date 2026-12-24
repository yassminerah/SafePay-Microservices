package tn.esprit.wallet;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import tools.jackson.databind.json.JsonMapper;
import tn.esprit.wallet.messaging.UserStatusListener;
import tn.esprit.wallet.services.WalletService;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;

class UserStatusListenerTest {
    private final WalletService wallets = mock(WalletService.class);
    private final UserStatusListener listener = new UserStatusListener(JsonMapper.builder().build(), wallets);
    private Message message(String key, String body) {
        MessageProperties props = new MessageProperties();
        props.setReceivedRoutingKey(key);
        return new Message(body.getBytes(StandardCharsets.UTF_8), props);
    }
    @Test void suspension() {
        UUID id = UUID.randomUUID();
        listener.onUserStatus(message("user.suspended", "{\"userId\":\"" + id + "\"}"));
        verify(wallets).setUserSuspended(id, true);
    }
    @Test void reactivation() {
        UUID id = UUID.randomUUID();
        listener.onUserStatus(message("user.reactivated", "{\"userId\":\"" + id + "\"}"));
        verify(wallets).setUserSuspended(id, false);
    }
    @Test void unknownRoutingKeyRejected() {
        assertThatThrownBy(() -> listener.onUserStatus(message("user.deleted", "{}"))).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(wallets);
    }
    @Test void missingUserIdRejected() {
        assertThatThrownBy(() -> listener.onUserStatus(message("user.suspended", "{}"))).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(wallets);
    }
}
