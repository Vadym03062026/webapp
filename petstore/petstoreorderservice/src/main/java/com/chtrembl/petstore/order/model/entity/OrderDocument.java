package com.chtrembl.petstore.order.model.entity;

import com.azure.spring.data.cosmos.core.mapping.Container;
import com.azure.spring.data.cosmos.core.mapping.PartitionKey;
import com.chtrembl.petstore.order.model.Product;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;

import java.util.ArrayList;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Container(containerName = "orders")
public class OrderDocument {

    @Id
    private String id;

    @PartitionKey
    private String partitionKey;

    private String email;

    @Builder.Default
    private List<Product> products = new ArrayList<>();

    private String status;

    @Builder.Default
    private Boolean complete = false;
}
