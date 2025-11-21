package com.tricol.services;

import com.tricol.dtos.request.DeliveryNoteRequest;
import com.tricol.dtos.request.DeliveryNoteLineRequest;
import com.tricol.dtos.response.DeliveryNoteResponse;
import com.tricol.dtos.response.DeliveryNoteLineResponse;
import com.tricol.entities.*;
import com.tricol.entities.enums.DeliveryNoteStatus;
import com.tricol.entities.enums.ExitReason;
import com.tricol.repositories.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DeliveryNoteService {

    private final DeliveryNoteRepository deliveryNoteRepository;
    private final ProductRepository productRepository;
    private final StockService stockService;  // For FIFO consumption

    // CREATE (DRAFT)
    @Transactional
    public DeliveryNoteResponse create(DeliveryNoteRequest request) {

        DeliveryNote note = DeliveryNote.builder()
                .deliveryNoteNumber(generateNoteNumber())
                .workshop(request.getWorkshop())
                .exitDate(request.getExitDate() != null ? request.getExitDate() : LocalDate.now())
                .exitReason(request.getExitReason() != null
                        ? ExitReason.valueOf(request.getExitReason())
                        : ExitReason.PRODUCTION)
                .status(DeliveryNoteStatus.DRAFT)
                .build();

        for (DeliveryNoteLineRequest lineRequest : request.getLines()) {
            Product product = productRepository.findById(lineRequest.getProductId())
                    .orElseThrow(() -> new IllegalArgumentException("Product not found with id: " + lineRequest.getProductId()));

            DeliveryNoteLine line = DeliveryNoteLine.builder()
                    .product(product)
                    .quantity(lineRequest.getQuantity())
                    .build();

            note.addLine(line);
        }

        DeliveryNote saved = deliveryNoteRepository.save(note);
        return mapToResponse(saved);
    }

    public List<DeliveryNoteResponse> findAll() {
        return deliveryNoteRepository.findAll().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    public DeliveryNoteResponse findById(Long id) {
        DeliveryNote note = deliveryNoteRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Delivery note not found with id: " + id));
        return mapToResponse(note);
    }

    public List<DeliveryNoteResponse> findByWorkshop(String workshop) {
        return deliveryNoteRepository.findByWorkshop(workshop).stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    public List<DeliveryNoteResponse> findByStatus(DeliveryNoteStatus status) {
        return deliveryNoteRepository.findByStatus(status).stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Transactional
    public DeliveryNoteResponse update(Long id, DeliveryNoteRequest request) {
        DeliveryNote note = deliveryNoteRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Delivery note not found with id: " + id));

        if (note.getStatus() != DeliveryNoteStatus.DRAFT) {
            throw new IllegalArgumentException("Cannot modify delivery note with status: " + note.getStatus());
        }

        note.setWorkshop(request.getWorkshop());
        note.setExitDate(request.getExitDate() != null ? request.getExitDate() : note.getExitDate());
        if (request.getExitReason() != null) {
            note.setExitReason(ExitReason.valueOf(request.getExitReason()));
        }

        note.getLines().clear();

        for (DeliveryNoteLineRequest lineRequest : request.getLines()) {
            Product product = productRepository.findById(lineRequest.getProductId())
                    .orElseThrow(() -> new IllegalArgumentException("Product not found with id: " + lineRequest.getProductId()));

            DeliveryNoteLine line = DeliveryNoteLine.builder()
                    .product(product)
                    .quantity(lineRequest.getQuantity())
                    .build();

            note.addLine(line);
        }

        DeliveryNote saved = deliveryNoteRepository.save(note);
        return mapToResponse(saved);
    }

    @Transactional
    public DeliveryNoteResponse validate(Long id) {
        DeliveryNote note = deliveryNoteRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Delivery note not found with id: " + id));

        if (note.getStatus() != DeliveryNoteStatus.DRAFT) {
            throw new IllegalArgumentException("Can only validate DRAFT delivery notes. Current status: " + note.getStatus());
        }

        if (note.getLines().isEmpty()) {
            throw new IllegalArgumentException("Cannot validate empty delivery note");
        }

        String reference = "DELIVERY-" + note.getId();

        for (DeliveryNoteLine line : note.getLines()) {
            stockService.consumeStockFIFO(
                    line.getProduct(),
                    line.getQuantity(),
                    reference
            );
        }

        note.setStatus(DeliveryNoteStatus.VALIDATED);
        note.setValidatedAt(LocalDateTime.now());

        DeliveryNote saved = deliveryNoteRepository.save(note);
        return mapToResponse(saved);
    }

    @Transactional
    public DeliveryNoteResponse cancel(Long id) {
        DeliveryNote note = deliveryNoteRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Delivery note not found with id: " + id));

        if (note.getStatus() == DeliveryNoteStatus.VALIDATED) {
            throw new IllegalArgumentException("Cannot cancel validated delivery note");
        }

        note.setStatus(DeliveryNoteStatus.CANCELLED);

        DeliveryNote saved = deliveryNoteRepository.save(note);
        return mapToResponse(saved);
    }

    @Transactional
    public void delete(Long id) {
        DeliveryNote note = deliveryNoteRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Delivery note not found with id: " + id));

        if (note.getStatus() != DeliveryNoteStatus.DRAFT) {
            throw new IllegalArgumentException("Cannot delete delivery note with status: " + note.getStatus());
        }

        deliveryNoteRepository.delete(note);
    }

    private String generateNoteNumber() {
        return "DN-" + LocalDate.now().getYear() + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
    }

    private DeliveryNoteResponse mapToResponse(DeliveryNote note) {
        return DeliveryNoteResponse.builder()
                .id(note.getId())
                .deliveryNoteNumber(note.getDeliveryNoteNumber())
                .workshop(note.getWorkshop())
                .exitDate(note.getExitDate())
                .exitReason(note.getExitReason().name())
                .status(note.getStatus().name())
                .lines(note.getLines().stream()
                        .map(this::mapLineToResponse)
                        .collect(Collectors.toList()))
                .createdAt(note.getCreatedAt())
                .validatedAt(note.getValidatedAt())
                .build();
    }

    private DeliveryNoteLineResponse mapLineToResponse(DeliveryNoteLine line) {
        return DeliveryNoteLineResponse.builder()
                .id(line.getId())
                .productId(line.getProduct().getId())
                .productReference(line.getProduct().getReference())
                .productName(line.getProduct().getName())
                .quantity(line.getQuantity())
                .unitOfMeasure(line.getProduct().getUnitOfMeasure())
                .build();
    }
}