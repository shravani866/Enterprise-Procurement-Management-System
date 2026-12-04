package com.vidzai.procurement.service;

import com.vidzai.procurement.dto.HealthStatusResponse;
import com.vidzai.procurement.repository.ApprovalRuleRepository;
import com.vidzai.procurement.repository.DepartmentRepository;
import com.vidzai.procurement.repository.ProcurementCategoryRepository;
import com.vidzai.procurement.repository.RoleRepository;
import com.vidzai.procurement.repository.SupplierRepository;
import com.vidzai.procurement.repository.UserRepository;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Provides runtime health diagnostics, database connectivity verification,
 * and baseline master data counts for system readiness checks.
 */
@Service
public class SystemHealthService {

    private final DataSource dataSource;
    private final RoleRepository roleRepository;
    private final UserRepository userRepository;
    private final DepartmentRepository departmentRepository;
    private final ProcurementCategoryRepository categoryRepository;
    private final SupplierRepository supplierRepository;
    private final ApprovalRuleRepository approvalRuleRepository;
    private final String applicationName;

    public SystemHealthService(
            DataSource dataSource,
            RoleRepository roleRepository,
            UserRepository userRepository,
            DepartmentRepository departmentRepository,
            ProcurementCategoryRepository categoryRepository,
            SupplierRepository supplierRepository,
            ApprovalRuleRepository approvalRuleRepository,
            @Value("${spring.application.name:enterprise-procurement-system}") String applicationName
    ) {
        this.dataSource = dataSource;
        this.roleRepository = roleRepository;
        this.userRepository = userRepository;
        this.departmentRepository = departmentRepository;
        this.categoryRepository = categoryRepository;
        this.supplierRepository = supplierRepository;
        this.approvalRuleRepository = approvalRuleRepository;
        this.applicationName = applicationName;
    }

    /**
     * Checks live database connectivity and summarizes seeded master data counts.
     *
     * @return current {@link HealthStatusResponse} snapshot
     */
    @Transactional(readOnly = true)
    public HealthStatusResponse getHealthStatus() {
        String dbProduct = resolveDatabaseProduct();
        Map<String, Long> counts = new LinkedHashMap<>();
        counts.put("roles", roleRepository.count());
        counts.put("users", userRepository.count());
        counts.put("departments", departmentRepository.count());
        counts.put("categories", categoryRepository.count());
        counts.put("suppliers", supplierRepository.count());
        counts.put("approvalRules", approvalRuleRepository.count());

        return new HealthStatusResponse(
                "UP",
                applicationName,
                dbProduct,
                Instant.now(),
                counts
        );
    }

    private String resolveDatabaseProduct() {
        try (Connection connection = dataSource.getConnection()) {
            return connection.getMetaData().getDatabaseProductName();
        } catch (SQLException ex) {
            throw new IllegalStateException("Unable to verify database connectivity", ex);
        }
    }
}
