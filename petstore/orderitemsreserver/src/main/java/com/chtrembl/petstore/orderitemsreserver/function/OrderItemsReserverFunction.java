package com.chtrembl.petstore.orderitemsreserver.function;

import com.azure.storage.blob.BlobClient;
import com.azure.storage.blob.BlobContainerClient;
import com.azure.storage.blob.BlobServiceClient;
import com.azure.storage.blob.BlobServiceClientBuilder;
import com.chtrembl.petstore.orderitemsreserver.model.OrderReservationRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.microsoft.azure.functions.ExecutionContext;
import com.microsoft.azure.functions.HttpMethod;
import com.microsoft.azure.functions.HttpRequestMessage;
import com.microsoft.azure.functions.HttpResponseMessage;
import com.microsoft.azure.functions.HttpStatus;
import com.microsoft.azure.functions.annotation.AuthorizationLevel;
import com.microsoft.azure.functions.annotation.FunctionName;
import com.microsoft.azure.functions.annotation.HttpTrigger;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.logging.Logger;

public class OrderItemsReserverFunction {

    private static final ObjectMapper OBJECT_MAPPER =
            new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    @FunctionName("reserveOrderItems")
    public HttpResponseMessage run(
            @HttpTrigger(
                    name = "req",
                    methods = {HttpMethod.POST},
                    authLevel = AuthorizationLevel.ANONYMOUS,
                    route = "reserve")
            HttpRequestMessage<Optional<String>> request,
            ExecutionContext context) {
        Logger log = context.getLogger();
        log.info("OrderItemsReserver triggered");
        String body = request.getBody().orElse("").trim();
        if (body.isEmpty()) {
            return request.createResponseBuilder(HttpStatus.BAD_REQUEST)
                    .body("Request body must not be empty")
                    .build();
        }
        try {
            OrderReservationRequest reservation =
                    OBJECT_MAPPER.readValue(body, OrderReservationRequest.class);
            if (reservation.getSessionId() == null || reservation.getSessionId().isBlank()) {
                return request.createResponseBuilder(HttpStatus.BAD_REQUEST)
                        .body("sessionId is required")
                        .build();
            }
            String prettyJson = OBJECT_MAPPER.writeValueAsString(reservation);
            String blobName = reservation.getSessionId() + ".json";
            uploadToBlob(blobName, prettyJson, log);
            log.info("Reservation stored: " + blobName);
            return request.createResponseBuilder(HttpStatus.OK)
                    .body("Reservation stored: " + blobName)
                    .build();
        } catch (Exception e) {
            log.severe("Failed to process reservation: " + e.getMessage());
            return request.createResponseBuilder(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Error: " + e.getMessage())
                    .build();
        }
    }

    private void uploadToBlob(String blobName, String json, Logger log) {
        String connectionString = System.getenv("AZURE_STORAGE_CONNECTION_STRING");
        String containerName   = Optional.ofNullable(System.getenv("RESERVATION_CONTAINER_NAME"))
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
