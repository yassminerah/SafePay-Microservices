package tn.esprit.wallet.messaging;

import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;
import tn.esprit.wallet.services.WalletService;

@Component
public class UserStatusListener {
    private final JsonMapper json;
    private final WalletService wallets;

    public UserStatusListener(JsonMapper json, WalletService wallets) {
        this.json = json;
        this.wallets = wallets;
    }

    @RabbitListener(queues = RabbitTopology.USER_STATUS_QUEUE)
    public void onUserStatus(Message message) {
        String routingKey = message.getMessageProperties().getReceivedRoutingKey();
        if (!"user.suspended".equals(routingKey) && !"user.reactivated".equals(routingKey))
            throw new IllegalArgumentException("Unexpected user event: " + routingKey);
        UserStatusEvent event = json.readValue(message.getBody(), UserStatusEvent.class);
        if (event == null || event.userId() == null)
            throw new IllegalArgumentException("User event requires userId");
        wallets.setUserSuspended(event.userId(), "user.suspended".equals(routingKey));
    }
}
