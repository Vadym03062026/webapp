package com.chtrembl.petstoreapp.model;

import java.util.List;

public record ReservationPayload(String sessionId,
                                 String orderId,
                                 String email,
                                 String status,
                                 List<Product> products) {
}
