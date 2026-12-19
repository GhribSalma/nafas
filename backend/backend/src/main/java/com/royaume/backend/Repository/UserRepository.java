package com.royaume.backend.Repository;

import com.royaume.backend.Entity.User;
import com.royaume.backend.Entity.Role;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.List;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByUsername(String username);
    Optional<User> findByEmail(String email);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findLockedById(@Param("id") Long id);

    @Transactional
    @Modifying
    @Query("update User u set u.phoneE164 = :phone where u.email = :email")
    int updatePhone(@Param("email") String email, @Param("phone") String phone);

    boolean existsByEmail(String email);
    List<User> findByRoleOrderByPrenomAsc(Role role);
}