package com.chtrembl.petstore.orderitemsreserver.function;

import com.azure.storage.blob.BlobClient;
import com.azure.storage.blob.BlobContainerClient;
import com.azure.storage.blob.BlobServiceClient;
import com.azure.storage.blob.BlobServiceClientBuilder;
import com.chtrembl.petstore.orderitemsreserver.model.OrderReservationRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.microsoft.azure.functions.ExecutionContext;
import com.microsoft.azure.functions.annotation.FunctionName;
import com.microsoft.azure.functions.annotation.ServiceBusQueueTrigger;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.logging.Logger;

public class OrderItemsReserverFunction {

    private static final ObjectMapper OBJECT_MAPPER =
            new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    private static final int MAX_ATTEMPTS = 3;
    private static final long INITIAL_BACKOFF_MS = 500L;

    @FunctionName("reserveOrderItems")
    public void run(
            @ServiceBusQueueTrigger(
                    name = "message",
                    queueName = "%SERVICE_BUS_QUEUE_NAME%",
                    connection = "ServiceBusConnection")
            String message,
            ExecutionContext context) {

        Logger log = context.getLogger();
        log.info("OrderItemsReserver triggered by Service Bus message");

        String body = message == null ? "" : message.trim();
        if (body.isEmpty()) {
            log.warning("Received empty Service Bus message; skipping (will not retry)");
            return;
        }

        OrderReservationRequest reservation;
        try {
            reservation = OBJECT_MAPPER.readValue(body, OrderReservationRequest.class);
        } catch (Exception e) {
            // A malformed message will never parse correctly no matter how many
            // times we retry it, so fail fast and let it go straight to the DLQ
            // (queue is provisioned with maxDeliveryCount = 1).
            log.severe("Malformed reservation message, sending to DLQ: " + e.getMessage());
            throw new RuntimeException("Malformed reservation message", e);
        }

        if (reservation.getSessionId() == null || reservation.getSessionId().isBlank()) {
            log.severe("Message missing sessionId, sending to DLQ: " + body);
            throw new RuntimeException("Reservation message missing sessionId");
        }

        String blobName = reservation.getSessionId() + ".json";
        Exception lastFailure = null;

        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                String prettyJson = OBJECT_MAPPER.writeValueAsString(reservation);
                uploadToBlob(blobName, prettyJson, log);
                log.info("Reservation stored on attempt " + attempt + ": " + blobName);
                return; // success — message will be auto-completed
            } catch (Exception e) {
                lastFailure = e;
                log.warning("Attempt " + attempt + "/" + MAX_ATTEMPTS
                        + " failed to upload reservation " + blobName + ": " + e.getMessage());
                if (attempt < MAX_ATTEMPTS) {
                    sleepWithBackoff(attempt);
                }
            }
        }

        // All MAX_ATTEMPTS attempts failed. Throw so the Functions host reports
        // this invocation as failed. With the queue's maxDeliveryCount set to 1,
        // Service Bus will move the message straight to the dead-letter queue —
        // the Logic App watching the DLQ picks it up from there and emails the
        // manager with the order details (still intact in the message body) for
        // manual processing.
        log.severe("Giving up after " + MAX_ATTEMPTS + " attempts for " + blobName
                + "; message will be dead-lettered: "
                + (lastFailure != null ? lastFailure.getMessage() : "unknown error"));
        throw new RuntimeException(
                "Failed to store reservation " + blobName + " after " + MAX_ATTEMPTS + " attempts",
                lastFailure);
    }

    private void sleepWithBackoff(int attempt) {
        try {
            long delay = INITIAL_BACKOFF_MS * (1L << (attempt - 1)); // 500ms, 1000ms, 2000ms...
            Thread.sleep(delay);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }

    private void uploadToBlob(String blobName, String json, Logger log) {
        String connectionString = System.getenv("AZURE_STORAGE_CONNECTION_STRING");
        String containerName = Optional.ofNullable(System.getenv("RESERVATION_CONTAINER_NAME"))
                .filter(s -> !s.isBlank())
                .orElse("reservations");

        BlobServiceClient serviceClient = new BlobServiceClientBuilder()
                .connectionString(connectionString)
                .buildClient();

        BlobContainerClient containerClient = serviceClient.getBlobContainerClient(containerName);
        if (!containerClient.exists()) {
            containerClient.create();
            log.info("Created blob container: " + containerName);
        }

        BlobClient blobClient = containerClient.getBlobClient(blobName);
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        // overwrite = true → same session always replaces the previous file
        blobClient.upload(new ByteArrayInputStream(bytes), bytes.length, true);
        log.info("Uploaded blob: " + blobName + " (" + bytes.length + " bytes)");
    }
}
