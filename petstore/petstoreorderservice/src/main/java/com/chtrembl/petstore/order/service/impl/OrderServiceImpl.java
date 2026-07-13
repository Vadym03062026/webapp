package com.chtrembl.petstore.order.service.impl;

import com.chtrembl.petstore.order.exception.OrderNotFoundException;
import com.chtrembl.petstore.order.model.Order;
import com.chtrembl.petstore.order.model.Product;
import com.chtrembl.petstore.order.model.entity.OrderDocument;
import com.chtrembl.petstore.order.repository.OrderRepository;
import com.chtrembl.petstore.order.service.OrderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor
public class OrderServiceImpl implements OrderService {

    private final OrderRepository orderRepository;
    private final ProductService productService;

    @Override
    public Order getOrCreateOrder(String orderId) {
        log.info("Getting or creating order: {}", orderId);
        return orderRepository.findById(orderId)
                .map(this::toModel)
                .orElseGet(() -> {
                    log.info("Order not found, creating new order: {}", orderId);
                    OrderDocument newDoc = OrderDocument.builder()
                            .id(orderId)
                            .partitionKey(orderId)
                            .products(new ArrayList<>())
                            .status(Order.Status.PLACED.toString())
                            .complete(false)
                            .build();
                    orderRepository.save(newDoc);
                    return toModel(newDoc);
                });
    }

    @Override
    public Order getOrderById(String orderId) {
        log.info("Retrieving order: {}", orderId);

        if (orderId == null || orderId.trim().isEmpty()) {
            throw new IllegalArgumentException("Order ID cannot be null or empty");
        }

        return orderRepository.findById(orderId)
                .map(this::toModel)
                .orElseThrow(() -> {
                    log.warn("Order not found: {}", orderId);
                    return new OrderNotFoundException("Order with ID " + orderId + " not found");
                });
    }

    @Override
    public Order updateOrder(Order order) {
        log.info("Updating order: {}", order.getId());
        if (order.getProducts() != null && !order.getProducts().isEmpty()) {
            List<Product> availableProducts = productService.getAvailableProducts();
            validateProductsExist(order.getProducts(), availableProducts);
        }
        OrderDocument doc = orderRepository.findById(order.getId())
                .orElseGet(() -> {
                    log.info("Order not found during update, creating: {}", order.getId());
                    return OrderDocument.builder()
                            .id(order.getId())
                            .partitionKey(order.getId())
                            .products(new ArrayList<>())
                            .status(Order.Status.PLACED.toString())
                            .complete(false)
                            .build();
                });
        doc.setEmail(order.getEmail());
        if (order.getStatus() != null) {
            doc.setStatus(order.getStatus().toString());
        }
        Boolean isComplete = order.getComplete();
        if (isComplete != null && isComplete) {
            log.info("Completing order {} - clearing products", order.getId());
            doc.setProducts(new ArrayList<>());
            doc.setComplete(true);
        } else {
            doc.setComplete(isComplete != null ? isComplete : false);
            updateOrderProducts(doc, order.getProducts());
        }
        orderRepository.save(doc);
        return toModel(doc);
    }

    @Override
    public void enrichOrderWithProductDetails(Order order, List<Product> availableProducts) {
        if (order.getProducts() == null || availableProducts == null) {
            log.warn("Cannot enrich order: order.products={}, availableProducts={}",
                    order.getProducts(), availableProducts != null ? availableProducts.size() : "null");
            return;
        }

        log.info("Enriching order {} with {} available products", order.getId(), availableProducts.size());

        for (Product orderProduct : order.getProducts()) {
            String originalName = orderProduct.getName();
            String originalURL = orderProduct.getPhotoURL();

            Optional<Product> foundProduct = availableProducts.stream()
                    .filter(p -> p.getId().equals(orderProduct.getId()))
                    .findFirst();

            if (foundProduct.isPresent()) {
                Product availableProduct = foundProduct.get();
                orderProduct.setName(availableProduct.getName());
                orderProduct.setPhotoURL(availableProduct.getPhotoURL());

                log.info("Enriched product {}: '{}' -> '{}', URL: '{}' -> '{}'",
                        orderProduct.getId(), originalName, availableProduct.getName(),
                        originalURL, availableProduct.getPhotoURL());
            } else {
                log.warn("Product with id {} not found in available products during enrichment",
                        orderProduct.getId());
            }
        }
    }

    private void validateProductsExist(List<Product> orderProducts, List<Product> availableProducts) {
        if (orderProducts == null || orderProducts.isEmpty()) {
            return;
        }

        List<Long> requestedProductIds = orderProducts.stream()
                .map(Product::getId)
                .filter(id -> id != null)
                .collect(Collectors.toList());

        List<Long> availableProductIds = availableProducts.stream()
                .map(Product::getId)
                .filter(id -> id != null)
                .collect(Collectors.toList());

        List<Long> missingProductIds = requestedProductIds.stream()
                .filter(id -> !availableProductIds.contains(id))
                .collect(Collectors.toList());

        if (!missingProductIds.isEmpty()) {
            String errorMessage = String.format("Products with IDs %s are not available or do not exist",
                    missingProductIds);
            log.warn("Product validation failed for order: {}", errorMessage);
            throw new IllegalArgumentException(errorMessage);
        }

        log.debug("Product validation passed for {} products", requestedProductIds.size());
    }

    private void updateOrderProducts(OrderDocument doc, List<Product> incomingProducts) {
        if (incomingProducts == null || incomingProducts.isEmpty()) {
            return;
        }

        if (incomingProducts.size() == 1) {
            handleSingleProductUpdate(doc, incomingProducts.getFirst());
        } else {
            doc.setProducts(new ArrayList<>(incomingProducts));
        }
    }

    private void handleSingleProductUpdate(OrderDocument doc, Product incomingProduct) {
        List<Product> existingProducts = doc.getProducts();
        if (existingProducts == null) {
            existingProducts = new ArrayList<>();
            doc.setProducts(existingProducts);
        }

        Integer quantity = incomingProduct.getQuantity();

        Optional<Product> existingProductOpt = existingProducts.stream()
                .filter(p -> p.getId().equals(incomingProduct.getId()))
                .findFirst();

        if (existingProductOpt.isPresent()) {
            Product existingProduct = existingProductOpt.get();
            int currentQuantity = existingProduct.getQuantity();
            int newQuantity = currentQuantity + quantity;

            log.info("Updating product {} quantity: {} + {} = {}",
                    incomingProduct.getId(), currentQuantity, quantity, newQuantity);

            if (newQuantity <= 0) {
                existingProducts.removeIf(p -> p.getId().equals(incomingProduct.getId()));
                log.info("Removed product {} from order {} (quantity became {})",
                        incomingProduct.getId(), doc.getId(), newQuantity);
            } else if (newQuantity <= 10) {
                existingProduct.setQuantity(newQuantity);
                log.info("Updated product {} quantity to {} in order {}",
                        incomingProduct.getId(), newQuantity, doc.getId());
            } else {
                existingProduct.setQuantity(10);
                log.warn("Quantity capped at maximum (10) for product {} in order {}",
                        incomingProduct.getId(), doc.getId());
            }
        } else {
            if (quantity > 0) {
                int finalQuantity = Math.min(quantity, 10);
                existingProducts.add(Product.builder()
                        .id(incomingProduct.getId())
                        .quantity(finalQuantity)
                        .name(incomingProduct.getName())
                        .photoURL(incomingProduct.getPhotoURL())
                        .build());

                log.info("Added new product {} with quantity {} to order {}",
                        incomingProduct.getId(), finalQuantity, doc.getId());

                if (quantity > 10) {
                    log.warn("Quantity reduced to maximum (10) for new product {} in order {}",
                            incomingProduct.getId(), doc.getId());
                }
            } else {
                log.info("Ignoring request to add product {} with non-positive quantity {} to order {}",
                        incomingProduct.getId(), quantity, doc.getId());
            }
        }
    }

    private Order toModel(OrderDocument doc) {
        return Order.builder()
                .id(doc.getId())
                .email(doc.getEmail())
                .products(doc.getProducts() != null ? doc.getProducts() : new ArrayList<>())
                .status(Order.Status.fromValue(doc.getStatus()))
                .complete(doc.getComplete())
                .build();
    }
}
