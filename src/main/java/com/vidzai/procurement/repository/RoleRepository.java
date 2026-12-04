package com.vidzai.procurement.repository;

import com.vidzai.procurement.entity.Role;
import com.vidzai.procurement.entity.enums.RoleName;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoleRepository extends JpaRepository<Role, Long> {
    Optional<Role> findByName(RoleName name);
}
