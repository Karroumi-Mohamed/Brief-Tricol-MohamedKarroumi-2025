package com.tricol.services;

import com.tricol.dtos.request.OrderLineRequest;
import com.tricol.dtos.request.OrderRequest;
import com.tricol.dtos.response.OrderLineResponse;
import com.tricol.dtos.response.OrderResponse;
import com.tricol.dtos.response.SupplierResponse;
import com.tricol.entities.Order;
import com.tricol.entities.OrderLine;
import com.tricol.entities.Product;
import com.tricol.entities.Supplier;
import com.tricol.entities.enums.OrderStatus;
import com.tricol.repositories.OrderRepository;
import com.tricol.repositories.ProductRepository;
import com.tricol.repositories.SupplierRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderRepository orderRepository;
    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;
    private final StockService stockService;

    @Transactional
    public OrderResponse create(OrderRequest request){
        Supplier supplier = supplierRepository.findById(request.getSupplierId())
                .orElseThrow(() -> new IllegalArgumentException("Supplier with id " + request.getSupplierId() + " not found."));

        Order order = Order.builder()
                .orderNumber(generateOrderNumber())
                .supplier(supplier)
                .orderDate(request.getOrderDate() != null ? request.getOrderDate() : LocalDate.now())
                .orderStatus(OrderStatus.PENDING)
                .build();

        for (OrderLineRequest lineRequest : request.getLines()){
            Product product = productRepository.findById(lineRequest.getProductId())
                    .orElseThrow(() -> new IllegalArgumentException("Product with id " + lineRequest.getProductId() + " not found."));

            OrderLine line = OrderLine.builder()
                    .product(product)
                    .quantity(lineRequest.getQuantity())
                    .unitPrice(lineRequest.getUnitPrice())
                    .build();

            order.addLine(line);
        }

        order.calculateTotalAmount();

        Order saved = orderRepository.save(order);
        return mapToResponse(saved);
    }

    public List<OrderResponse> findAll(){
        return orderRepository.findAll().stream()
                .map(this::mapToResponse)
                .toList();
    }

    private OrderResponse findById(Long id) {
        Order order = orderRepository.findById(id).orElseThrow(() ->
                new IllegalArgumentException("Order with id " + id + " not found.")
        );

        return mapToResponse(order);
    }


    public List<OrderResponse> findBySupplierId(Long supplierId){
        return orderRepository.findBySupplierId(supplierId).stream()
                .map(this::mapToResponse)
                .toList();
    }

    @Transactional
    public OrderResponse update(Long id, OrderRequest request){
        Order order = orderRepository.findById(id).orElseThrow(
                () -> new IllegalArgumentException("Order with id " + id + " not found.")
        );

        if (order.getOrderStatus() != OrderStatus.PENDING) {
            throw new IllegalArgumentException("Only orders with PENDING status can be updated.");
        }

        if (!request.getSupplierId().equals(order.getSupplier().getId())) {
            Supplier supplier = supplierRepository.findById(request.getSupplierId())
                    .orElseThrow(() -> new IllegalArgumentException("Supplier with id " + request.getSupplierId() + " not found."));
            order.setSupplier(supplier);
        }

        order.getLines().clear();

        for (OrderLineRequest lineRequest : request.getLines()){
            Product product = productRepository.findById(lineRequest.getProductId())
                    .orElseThrow(() -> new IllegalArgumentException("Product with id " + lineRequest.getProductId() + " not found."));

            OrderLine line = OrderLine.builder()
                    .product(product)
                    .quantity(lineRequest.getQuantity())
                    .unitPrice(lineRequest.getUnitPrice())
                    .build();

            order.addLine(line);
        }

        order.calculateTotalAmount();

        Order updated = orderRepository.save(order);
        return mapToResponse(updated);
    }

    @Transactional
    public void delete(Long id){
        Order order = orderRepository.findById(id).orElseThrow(
                () -> new IllegalArgumentException("Order with id " + id + " not found.")
        );

        if (order.getOrderStatus() != OrderStatus.PENDING) {
            throw new IllegalArgumentException("Only orders with PENDING status can be deleted.");
        }

        orderRepository.delete(order);
    }

    @Transactional
    public OrderResponse receiveOrder(Long id){
        Order order = orderRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Order with id " + id + " not found."));
        if (order.getOrderStatus() == OrderStatus.DELIVERED) {
            throw new IllegalArgumentException("Order with id " + id + " has already been delivered.");
        }

        if (order.getOrderStatus() == OrderStatus.CANCELED) {
            throw new IllegalArgumentException("Canceled order with id " + id + " cannot be received.");
        }

        for (OrderLine line: order.getLines()) {
            stockService.createStockEntry(
                    line.getProduct(),
                    order,
                    line.getQuantity(),
                    line.getUnitPrice()
            );
        }

        order.setOrderStatus(OrderStatus.DELIVERED);
        order.setDeliveryDate(LocalDate.now());

        Order saved = orderRepository.save(order);
        return mapToResponse(saved);
    }

    @Transactional
    public OrderResponse cancelOrder(Long id) {
        Order order = orderRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Order not found with id: " + id));

        if (order.getOrderStatus() == OrderStatus.DELIVERED) {
            throw new IllegalArgumentException("Cannot cancel delivered order");
        }

        order.setOrderStatus(OrderStatus.CANCELED);

        Order saved = orderRepository.save(order);
        return mapToResponse(saved);
    }

    private String generateOrderNumber() {
        return "ORD-" + LocalDate.now().getYear() + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    private OrderResponse mapToResponse(Order order) {
        return OrderResponse.builder()
                .id(order.getId())
                .orderNumber(order.getOrderNumber())
                .supplier(mapSupplierToResponse(order.getSupplier()))
                .orderDate(order.getOrderDate())
                .deliveryDate(order.getDeliveryDate())
                .totalAmount(order.getTotalAmount())
                .status(order.getOrderStatus().name())
                .lines(order.getLines().stream()
                        .map(this::mapLineToResponse)
                        .toList())
                .createdAt(order.getCreatedAt())
                .updatedAt(order.getUpdatedAt())
                .build();
    }

    private OrderLineResponse mapLineToResponse(OrderLine line) {
        return OrderLineResponse.builder()
                .id(line.getId())
                .productId(line.getProduct().getId())
                .productReference(line.getProduct().getReference())
                .productName(line.getProduct().getName())
                .quantity(line.getQuantity())
                .unitPrice(line.getUnitPrice())
                .subTotal(line.getSubTotal())
                .build();
    }

    private SupplierResponse mapSupplierToResponse(Supplier supplier) {
        return SupplierResponse.builder()
                .id(supplier.getId())
                .companyName(supplier.getCompanyName())
                .address(supplier.getAddress())
                .city(supplier.getCity())
                .contactPerson(supplier.getContactPerson())
                .contactPhone(supplier.getContactPhone())
                .email(supplier.getEmail())
                .ice(supplier.getIce())
                .createdAt(supplier.getCreatedAt())
                .build();
    }
}
