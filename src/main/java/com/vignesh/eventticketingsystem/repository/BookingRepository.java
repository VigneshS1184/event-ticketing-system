package com.vignesh.eventticketingsystem.repository;
import java.time.LocalDateTime;
import java.util.List;
import com.vignesh.eventticketingsystem.entity.Booking;
import com.vignesh.eventticketingsystem.entity.BookingStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
public interface BookingRepository extends JpaRepository<Booking, Long> {
    // Find all bookings belonging to a specific user
    List<Booking> findByUserId(Long userId);
    // Find a booking only if it belongs to this user
    Optional<Booking> findByIdAndUserId(Long bookingId, Long userId);

    List<Booking> findByEventIdAndStatus(Long eventId, BookingStatus status);
// Find expired bookings without locking them initially 
// Find expired bookings without locking them initially
List<Booking> findByStatusAndExpiresAtBefore(
    BookingStatus status,
    LocalDateTime time);
    
        // Lock a booking belonging to a specific user during payment confirmation
@Lock(LockModeType.PESSIMISTIC_WRITE)
@Query("""
       SELECT b FROM Booking b
       WHERE b.id = :bookingId AND b.user.id = :userId
       """)
Optional<Booking> findByIdAndUserIdWithLock(
        @Param("bookingId") Long bookingId,
        @Param("userId") Long userId
);
// Lock a booking by ID during expiration processing
@Lock(LockModeType.PESSIMISTIC_WRITE)
@Query("SELECT b FROM Booking b WHERE b.id = :bookingId")
Optional<Booking> findByIdWithLock(
        @Param("bookingId") Long bookingId
);
}