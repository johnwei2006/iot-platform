package com.iot.admin.product;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProductRepository {
    Optional<Product> findById(String id);
    Optional<Product> findByCode(String code);
    List<Product> findAll();
    List<Product> findByIdIn(Collection<String> ids);
    List<Product> findByIdInAndStatus(Collection<String> ids, String status);
    List<Product> findByStatus(String status);
    Product save(Product product);
    void delete(Product product);
}
