package com.chtrembl.petstore.order.service;

import com.chtrembl.petstore.order.model.Order;
import com.chtrembl.petstore.order.model.Product;

import java.util.List;

public interface OrderService {

    Order getOrderById(String orderId);

    Order getOrCreateOrder(String orderId);

    Order updateOrder(Order order);

    void enrichOrderWithProductDetails(Order order, List<Product> availableProducts);
}
