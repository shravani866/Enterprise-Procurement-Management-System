package com.vidzai.procurement.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.vidzai.procurement.dto.HealthStatusResponse;
import com.vidzai.procurement.repository.ApprovalRuleRepository;
import com.vidzai.procurement.repository.DepartmentRepository;
import com.vidzai.procurement.repository.ProcurementCategoryRepository;
import com.vidzai.procurement.repository.RoleRepository;
import com.vidzai.procurement.repository.SupplierRepository;
import com.vidzai.procurement.repository.UserRepository;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class SystemHealthServiceTest {

    @Mock
    private DataSource dataSource;
    @Mock
    private RoleRepository roleRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private DepartmentRepository departmentRepository;
    @Mock
    private ProcurementCategoryRepository categoryRepository;
    @Mock
    private SupplierRepository supplierRepository;
    @Mock
    private ApprovalRuleRepository approvalRuleRepository;

    @Test
    void getHealthStatusReturnsUpAndCounts() throws Exception {
        Connection connection = mock(Connection.class);
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getMetaData()).thenReturn(metaData);
        when(metaData.getDatabaseProductName()).thenReturn("PostgreSQL");

        when(roleRepository.count()).thenReturn(6L);
        when(userRepository.count()).thenReturn(6L);
        when(departmentRepository.count()).thenReturn(4L);
        when(categoryRepository.count()).thenReturn(4L);
        when(supplierRepository.count()).thenReturn(3L);
        when(approvalRuleRepository.count()).thenReturn(5L);

        SystemHealthService service = new SystemHealthService(
                dataSource,
                roleRepository,
                userRepository,
                departmentRepository,
                categoryRepository,
                supplierRepository,
                approvalRuleRepository,
                "enterprise-procurement-system"
        );

        HealthStatusResponse response = service.getHealthStatus();

        assertThat(response.status()).isEqualTo("UP");
        assertThat(response.databaseProduct()).isEqualTo("PostgreSQL");
        assertThat(response.seededCounts())
                .containsEntry("roles", 6L)
                .containsEntry("users", 6L)
                .containsEntry("approvalRules", 5L);
    }
}
