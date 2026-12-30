package com.turnero.api.repository;

import com.turnero.api.model.User;
import com.turnero.api.model.enums.AuthProvider;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    @Modifying
    @Query(value = """
            INSERT INTO users (name, email, auth_provider, auth_subject, role, created_at, updated_at)
            VALUES (:name, :email, 'GOOGLE', :subject, 'CUSTOMER', LOCALTIMESTAMP, LOCALTIMESTAMP)
            ON CONFLICT (auth_provider, auth_subject) DO NOTHING
            """, nativeQuery = true)
    void insertCustomerIfAbsent(@Param("name") String name, @Param("email") String email,
                                @Param("subject") String subject);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id and u.businessId = :businessId")
    Optional<User> findByIdAndBusinessIdForUpdate(@Param("id") Long id, @Param("businessId") Long businessId);

    boolean existsByIdAndBusinessId(Long id, Long businessId);

    Optional<User> findByAuthProviderAndAuthSubject(AuthProvider authProvider, String authSubject);

    @Query("""
            select u from User u
            where u.authProvider = :authProvider and u.authSubject = :authSubject
              and u.role <> com.turnero.api.model.enums.UserRole.CUSTOMER
            """)
    Optional<User> findInternalByAuthProviderAndAuthSubject(
            @Param("authProvider") AuthProvider authProvider, @Param("authSubject") String authSubject);
}
