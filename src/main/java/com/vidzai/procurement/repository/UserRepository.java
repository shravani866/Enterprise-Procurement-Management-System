package com.vidzai.procurement.repository;

import com.vidzai.procurement.entity.User;
import com.vidzai.procurement.entity.enums.RoleName;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByUsername(String username);
    Optional<User> findByEmail(String email);
    boolean existsByUsername(String username);
    boolean existsByEmail(String email);
    List<User> findByRoles_NameAndActiveTrue(RoleName roleName);
    List<User> findByActiveTrueOrderByFullNameAsc();
}
