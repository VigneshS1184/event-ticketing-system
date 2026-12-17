package com.vignesh.eventticketingsystem.repository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import com.vignesh.eventticketingsystem.entity.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface PaymentRepository
        extends JpaRepository<Payment, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Payment> findByBookingId(Long bookingId);

    @Query("SELECT p FROM Payment p WHERE p.booking.id = :bookingId")
    Optional<Payment> findByBookingIdForRefund(
            @Param("bookingId") Long bookingId);
}
