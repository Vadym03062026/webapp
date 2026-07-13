package com.chtrembl.petstore.product.service.impl;

import com.chtrembl.petstore.product.model.Category;
import com.chtrembl.petstore.product.model.Product;
import com.chtrembl.petstore.product.model.Tag;
import com.chtrembl.petstore.product.model.entity.ProductEntity;
import com.chtrembl.petstore.product.repository.ProductRepository;
import com.chtrembl.petstore.product.service.ProductService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
@Slf4j
@RequiredArgsConstructor
public class ProductServiceImpl implements ProductService {

    private final ProductRepository productRepository;

    @Override
    public List<Product> findProductsByStatus(List<String> status) {
        log.info("Finding products with status: {}", status);
        return productRepository.findByStatusIn(status).stream()
                .map(this::toModel)
                .toList();
    }

    @Override
    public Optional<Product> findProductById(Long productId) {
        log.info("Finding product with id: {}", productId);
        return productRepository.findById(productId)
                .map(this::toModel);
    }

    @Override
    public List<Product> getAllProducts() {
        log.info("Getting all products");
        return productRepository.findAll().stream()
                .map(this::toModel)
                .toList();
    }

    @Override
    public int getProductCount() {
        return (int) productRepository.count();
    }

    private Product toModel(ProductEntity entity) {
        Category category = Category.builder()
                .id(entity.getCategory().getId())
                .name(entity.getCategory().getName())
                .build();

        List<Tag> tags = entity.getTags().stream()
                .map(t -> Tag.builder()
                        .id(t.getId())
                        .name(t.getName())
                        .build())
                .toList();

        return Product.builder()
                .id(entity.getId())
                .name(entity.getName())
                .category(category)
                .photoURL(entity.getPhotoURL())
                .status(Product.Status.fromValue(entity.getStatus()))
                .tags(tags)
                .build();
    }
}
