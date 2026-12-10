package com.iot.admin.product;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProductOrgRepository {
    List<ProductOrg> findAll();
    Optional<ProductOrg> findById(String id);
    List<ProductOrg> findByOrgId(String orgId);
    List<ProductOrg> findByProductIds(Collection<String> productIds);
    List<ProductOrg> findByOrgIds(Collection<String> orgIds);
    Optional<ProductOrg> findByProductIdAndOrgId(String productId, String orgId);
    ProductOrg save(ProductOrg relation);
    void delete(ProductOrg relation);
    void deleteByOrgId(String orgId);
}
