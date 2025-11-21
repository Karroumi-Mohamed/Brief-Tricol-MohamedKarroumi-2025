package com.tricol.services;

import com.tricol.dtos.request.ProductRequest;
import com.tricol.dtos.response.ProductResponse;
import com.tricol.entities.Product;
import com.tricol.repositories.ProductRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ProductService {
    private final ProductRepository productRepository;

    @Transactional
    public ProductResponse create(ProductRequest request) {
        if (productRepository.existsByReference(request.getReference())) {
            throw new IllegalArgumentException("A product with the same reference already exists.");
        }

        Product product = Product.builder()
                .reference(request.getReference())
                .name(request.getName())
                .description(request.getDescription())
                .unitPrice(request.getUnitPrice())
                .category(request.getCategory())
                .currentStock(BigDecimal.ZERO)
                .reorderLevel(request.getReorderLevel())
                .unitOfMeasure(request.getUnitOfMeasure())
                .build();

        Product saved = productRepository.save(product);
        return mapToResponse(saved);
    }

    public List<ProductResponse> findAll() {
        return productRepository.findAll().stream()
                .map(this::mapToResponse)
                .toList();
    }

    public ProductResponse findById(Long id) {
        Product product = productRepository.findById(id).orElseThrow(() ->
                new IllegalArgumentException("Product with id " + id + " not found.")
        );

        return mapToResponse(product);
    }

    @Transactional
    public ProductResponse update(Long id, ProductRequest request) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Product with id " + id + " not found."));

        if (!request.getReference().equals(product.getReference())) {
            if (productRepository.existsByReference(request.getReference())) {
                throw new IllegalArgumentException("A product with the reference " + request.getReference() + " already exists.");
            }
        }

        product.setReference(request.getReference());
        product.setName(request.getName());
        product.setDescription(request.getDescription());
        product.setUnitPrice(request.getUnitPrice());
        product.setCategory(request.getCategory());
        product.setReorderLevel(request.getReorderLevel());
        product.setUnitOfMeasure(request.getUnitOfMeasure());

        Product updated = productRepository.save(product);
        return mapToResponse(updated);
    }

    @Transactional
    public void delete(Long id) {
        Product product = productRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("Product with id " + id + " not found."));
        if (product.getCurrentStock().compareTo(BigDecimal.ZERO) > 0) {
            throw new IllegalArgumentException("Cannot delete product with id " + id + " because it has stock available.");
        }

        productRepository.deleteById(id);
    }

    public List<ProductResponse> searchByCategory(String category) {
        return productRepository.findByCategory(category).stream()
                .map(this::mapToResponse)
                .toList();
    }

    public List<ProductResponse> searchByName(String name) {
        return productRepository.findByNameContainingIgnoreCase(name).stream()
                .map(this::mapToResponse)
                .toList();
    }

    public Product getEntityById(Long id) {
        return productRepository.findById(id).orElseThrow(() ->
                new IllegalArgumentException("Product with id " + id + " not found.")
        );
    }

    private ProductResponse mapToResponse(Product product) {
        boolean belowReorder = product.getReorderLevel() != null
                && product.getCurrentStock().compareTo(product.getReorderLevel()) <= 0;

        return ProductResponse.builder()
                .id(product.getId())
                .reference(product.getReference())
                .name(product.getName())
                .description(product.getDescription())
                .unitPrice(product.getUnitPrice())
                .category(product.getCategory())
                .currentStock(product.getCurrentStock())
                .reorderLevel(product.getReorderLevel())
                .unitOfMeasure(product.getUnitOfMeasure())
                .createdAt(product.getCreatedAt())
                .belowReorderLevel(belowReorder)
                .build();
    }
}