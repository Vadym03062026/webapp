package com.chtrembl.petstoreapp.messaging;

import com.azure.messaging.servicebus.ServiceBusClientBuilder;
import com.azure.messaging.servicebus.ServiceBusMessage;
import com.azure.messaging.servicebus.ServiceBusSenderClient;
import com.chtrembl.petstoreapp.model.Order;
import com.chtrembl.petstoreapp.model.ReservationPayload;
import com.chtrembl.petstoreapp.model.User;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Publishes an order-reservation message to Azure Service Bus every time a
 * customer's shopping cart changes within a session. Consumed downstream by
 * the OrderItemsReserver Service Bus-triggered Function.
 * <p>
 * Wire this into wherever the cart is currently mutated (add item / remove
 * item / change quantity) in the Order Service — call publishCartUpdate(...)
 * at the end of that operation, after the in-memory/session cart state is
 * updated.
 */
@Component
public class CartServiceBusPublisher {

    private static final Logger LOG = Logger.getLogger(CartServiceBusPublisher.class.getName());
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final User sessionUser;
    private final ServiceBusSenderClient senderClient;

    public CartServiceBusPublisher(
            User sessionUser,
            @Value("${azure.servicebus.connection-string}") String connectionString,
            @Value("${azure.servicebus.queue-name}") String queueName) {
        this.sessionUser = sessionUser;
        this.senderClient = new ServiceBusClientBuilder()
                .connectionString(connectionString)
                .sender()
                .queueName(queueName)
                .buildClient();
    }

    public void publishCartUpdate(Order order) {
        String sessionId = this.sessionUser.getSessionId();
        try {
            ReservationPayload payload = new ReservationPayload(
                    sessionId,
                    order.getId(),
                    order.getEmail(),
                    order.getStatus() != null ? order.getStatus().toString() : null,
                    order.getProducts()
            );

            String json = OBJECT_MAPPER.writeValueAsString(payload);

            ServiceBusMessage message = new ServiceBusMessage(json);
            message.setContentType("application/json");
            message.setSessionId(sessionId); // harmless no-op unless queue is session-enabled

            senderClient.sendMessage(message);
            LOG.info("Published cart update for session " + sessionId + " to Service Bus");
        } catch (Exception e) {
            // Publishing failures here are the Order Service's responsibility, not
            // the reserver's — log and let the request continue; the customer's
            // cart operation itself should not fail because of a messaging blip.
            LOG.log(Level.SEVERE, "Failed to publish cart update for session " + sessionId, e);
        }
    }

    @PreDestroy
    public void close() {
        senderClient.close();
    }

}
