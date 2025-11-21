package com.tricol.services;

import com.tricol.dtos.response.*;
import com.tricol.entities.Order;
import com.tricol.entities.Product;
import com.tricol.entities.StockLot;
import com.tricol.entities.StockMovement;
import com.tricol.entities.enums.MovementType;
import com.tricol.repositories.OrderRepository;
import com.tricol.repositories.ProductRepository;
import com.tricol.repositories.StockLotRepository;
import com.tricol.repositories.StockMovementRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class StockService {

    private final StockLotRepository stockLotRepository;
    private final StockMovementRepository stockMovementRepository;
    private final ProductRepository productRepository;

    @Transactional
    public void createStockEntry(Product product, Order order, BigDecimal quantity, BigDecimal purchasePrice) {
        StockLot lot = StockLot.builder()
                .lotNumber(generateLotNumber())
                .product(product)
                .order(order)
                .initialQuantity(quantity)
                .remainingQuantity(quantity)
                .purchasePrice(purchasePrice)
                .entryDate(LocalDateTime.now())
                .build();

        stockLotRepository.save(lot);

        StockMovement movement = StockMovement.builder()
                .product(product)
                .stockLot(lot)
                .quantity(quantity)
                .movementType(MovementType.ENTRY)
                .movementDate(LocalDateTime.now())
                .reference("ORDER-" + order.getId())
                .build();

        stockMovementRepository.save(movement);

        product.setCurrentStock(product.getCurrentStock().add(quantity));
        productRepository.save(product);
    }

    @Transactional
    public void consumeStockFIFO(Product product, BigDecimal quantityNeeded, String reference) {
        List<StockLot> availableLots = stockLotRepository.findAvailableLotsByProductIdOrderByEntryDateAsc(product.getId());

        BigDecimal totalAvailable = availableLots.stream()
                .map(StockLot::getRemainingQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        if (totalAvailable.compareTo(quantityNeeded) < 0) {
            throw new IllegalArgumentException(
                    "Insufficient stock for product: " + product.getName() +
                            ". Available: " + totalAvailable +
                            ", Requested: " + quantityNeeded
            );
        }

        BigDecimal remaining = quantityNeeded;

        for(StockLot lot : availableLots) {
            if (remaining.compareTo(BigDecimal.ZERO) <= 0) {
                break;
            }

            BigDecimal available = lot.getRemainingQuantity();
            BigDecimal toConsume;

            if (available.compareTo(remaining) >= 0) {
                toConsume = remaining;
                remaining = BigDecimal.ZERO;
            } else {
                toConsume = remaining;
                remaining = remaining.subtract(available);
            }

            lot.setRemainingQuantity(lot.getRemainingQuantity().subtract(toConsume));
            stockLotRepository.save(lot);

            StockMovement movement = StockMovement.builder()
                    .product(product)
                    .stockLot(lot)
                    .quantity(toConsume)
                    .movementType(MovementType.EXIT)
                    .movementDate(LocalDateTime.now())
                    .reference(reference)
                    .build();

            stockMovementRepository.save(movement);
        }

        product.setCurrentStock(product.getCurrentStock().subtract(quantityNeeded));
        productRepository.save(product);
    }

    public ProductStockResponse getProductStockDetails(Long productId) {
        Product product = productRepository.findById(productId).orElseThrow(() ->
                new IllegalArgumentException("Product with id " + productId + " not found.")
        );

        List<StockLot> lots = stockLotRepository.findAvailableLotsByProductIdOrderByEntryDateAsc(productId);

        BigDecimal totalQuantity = lots.stream()
                .map(StockLot::getRemainingQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal totalValue = lots.stream()
                .map(lot -> lot.getRemainingQuantity().multiply(lot.getPurchasePrice()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        boolean belowReorderLevel = product.getCurrentStock().compareTo(product.getReorderLevel()) <= 0;

        return ProductStockResponse.builder()
                .productId(product.getId())
                .productReference(product.getReference())
                .productName(product.getName())
                .unitOfMeasure(product.getUnitOfMeasure())
                .totalQuantity(totalQuantity)
                .totalValue(totalValue)
                .reorderLevel(product.getReorderLevel())
                .belowReorderLevel(belowReorderLevel)
                .lots(lots.stream().map(this::mapLotToResponse).toList())
                .build();
    }

    public List<ProductStockResponse> getAllProductsStock() {
        return productRepository.findAll().stream()
                .map(product -> getProductStockDetails(product.getId()))
                .toList();
    }

    public StockValuationResponse getStockValuation() {
        List<ProductStockResponse> products = getAllProductsStock();

        BigDecimal totalValue = products.stream()
                .map(ProductStockResponse::getTotalValue)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        int totalLots = products.stream()
                .mapToInt(p -> p.getLots().size())
                .sum();

        return StockValuationResponse.builder()
                .totalValue(totalValue)
                .totalProducts(products.size())
                .totalLots(totalLots)
                .calculatedAt(LocalDateTime.now())
                .products(products)
                .build();
    }

    public List<StockAlertResponse> getStockAlerts() {
        return productRepository.findProductsBelowReorderLevel().stream()
                .map(this::mapToAlertResponse)
                .toList();
    }

    // Get all stock movements
    public List<StockMovementResponse> getAllMovements() {
        return stockMovementRepository.findAll().stream()
                .map(this::mapMovementToResponse)
                .toList();
    }

    public List<StockMovementResponse> getMovementsByProductId(Long productId) {
        return stockMovementRepository.findByProductIdOrderByMovementDateDesc(productId).stream()
                .map(this::mapMovementToResponse)
                .toList();
    }



    private String generateLotNumber() {
        return "LOT-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    private StockLotResponse mapLotToResponse(StockLot lot) {
        return StockLotResponse.builder()
                .id(lot.getId())
                .lotNumber(lot.getLotNumber())
                .productId(lot.getProduct().getId())
                .productReference(lot.getProduct().getReference())
                .productName(lot.getProduct().getName())
                .orderId(lot.getOrder().getId())
                .orderNumber(lot.getOrder().getOrderNumber())
                .initialQuantity(lot.getInitialQuantity())
                .remainingQuantity(lot.getRemainingQuantity())
                .purchasePrice(lot.getPurchasePrice())
                .lotValue(lot.getRemainingQuantity().multiply(lot.getPurchasePrice()))
                .entryDate(lot.getEntryDate())
                .build();
    }

    private StockMovementResponse mapMovementToResponse(StockMovement movement) {
        return StockMovementResponse.builder()
                .id(movement.getId())
                .productId(movement.getProduct().getId())
                .productReference(movement.getProduct().getReference())
                .productName(movement.getProduct().getName())
                .stockLotId(movement.getStockLot().getId())
                .lotNumber(movement.getStockLot().getLotNumber())
                .movementType(movement.getMovementType().name())
                .quantity(movement.getQuantity())
                .movementDate(movement.getMovementDate())
                .reference(movement.getReference())
                .build();
    }

    private StockAlertResponse mapToAlertResponse(Product product) {
        BigDecimal deficit = product.getReorderLevel().subtract(product.getCurrentStock());

        String urgency;
        if (product.getCurrentStock().compareTo(BigDecimal.ZERO) == 0) {
            urgency = "OUT_OF_STOCK";
        } else if (deficit.compareTo(product.getReorderLevel().multiply(new BigDecimal("0.5"))) > 0) {
            urgency = "HIGH";
        } else if (deficit.compareTo(product.getReorderLevel().multiply(new BigDecimal("0.25"))) > 0) {
            urgency = "MEDIUM";
        } else {
            urgency = "LOW";
        }

        return StockAlertResponse.builder()
                .productId(product.getId())
                .productReference(product.getReference())
                .productName(product.getName())
                .currentStock(product.getCurrentStock())
                .reorderLevel(product.getReorderLevel())
                .deficit(deficit)
                .urgency(urgency)
                .build();
    }

}
