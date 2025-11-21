package com.tricol.services;

import com.tricol.dtos.request.SupplierRequest;
import com.tricol.dtos.response.SupplierResponse;
import com.tricol.entities.Supplier;
import com.tricol.repositories.SupplierRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class SupplierService {
    private final SupplierRepository supplierRepository;

    @Transactional
    public SupplierResponse create(SupplierRequest request) {
        if (request.getIce() != null && supplierRepository.existsByIce(request.getIce())) {
            throw new IllegalArgumentException("A supplier with the same ICE already exists.");
        }

        Supplier supplier = Supplier.builder()
                .companyName(request.getCompanyName())
                .address(request.getAddress())
                .city(request.getCity())
                .contactPerson(request.getContactPerson())
                .contactPhone(request.getContactPhone())
                .email(request.getEmail())
                .ice(request.getIce())
                .build();

        Supplier saved = supplierRepository.save(supplier);
        return mapToResponse(saved);
    }

    public List<SupplierResponse> findAll(){
        return supplierRepository.findAll().stream()
                .map(this::mapToResponse)
                .toList();
    }

   @Transactional
   public SupplierResponse update(Long id, SupplierRequest request) {
        Supplier supplier = supplierRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Supplier with id " + id + " not found."));

        if (request.getIce() != null && !request.getIce().equals(supplier.getIce())) {
            if (supplierRepository.existsByIce(request.getIce())) {
                throw new IllegalArgumentException("A supplier with the ICE " + request.getIce() + " already exists.");
            }
        }

        supplier.setCompanyName(request.getCompanyName());
        supplier.setAddress(request.getAddress());
        supplier.setCity(request.getCity());
        supplier.setContactPerson(request.getContactPerson());
        supplier.setContactPhone(request.getContactPhone());
        supplier.setEmail(request.getEmail());
        supplier.setIce(request.getIce());

        Supplier updated = supplierRepository.save(supplier);
        return mapToResponse(updated);
   }

   @Transactional
    public void delete(Long id) {
       if (!supplierRepository.existsById(id)) {
           throw new IllegalArgumentException("Supplier with id " + id + " not found.");
       }
       supplierRepository.deleteById(id);
   }


    private SupplierResponse mapToResponse(Supplier supplier) {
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
