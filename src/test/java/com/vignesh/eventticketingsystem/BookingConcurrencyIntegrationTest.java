package com.vignesh.eventticketingsystem;
import com.vignesh.eventticketingsystem.dto.PaymentVerificationRequest;
import com.vignesh.eventticketingsystem.dto.BookingCreateRequest;
import com.vignesh.eventticketingsystem.dto.RefundRequest;
import com.vignesh.eventticketingsystem.dto.RazorpayRefundResult;

import com.vignesh.eventticketingsystem.entity.Event;
import com.vignesh.eventticketingsystem.entity.Seat;
import com.vignesh.eventticketingsystem.entity.SeatStatus;
import com.vignesh.eventticketingsystem.entity.Booking;
import com.vignesh.eventticketingsystem.entity.Payment;
import com.vignesh.eventticketingsystem.entity.User;
import com.vignesh.eventticketingsystem.entity.RefundStatus;
import com.vignesh.eventticketingsystem.entity.BookingStatus;
import com.vignesh.eventticketingsystem.entity.PaymentStatus;

import com.vignesh.eventticketingsystem.exception.BookingException;

import com.vignesh.eventticketingsystem.repository.EventRepository;
import com.vignesh.eventticketingsystem.repository.SeatRepository;
import com.vignesh.eventticketingsystem.repository.BookingRepository;
import com.vignesh.eventticketingsystem.repository.PaymentRepository;
import com.vignesh.eventticketingsystem.repository.UserRepository;

import com.vignesh.eventticketingsystem.service.BookingService;
import com.vignesh.eventticketingsystem.service.RazorpayRefundClient;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import com.razorpay.RazorpayClient;
import com.razorpay.RazorpayException;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
// Authentication type for the confirmation worker
import org.springframework.security.core.Authentication;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import java.util.concurrent.ExecutionException;

@SpringBootTest
@ActiveProfiles("test")
@Import(IntegrationTestConfiguration.class)
class BookingConcurrencyIntegrationTest {

    @MockitoBean(name = "razorpayClient")
    private RazorpayClient razorpayClient;

    @MockitoBean
    private RazorpayRefundClient razorpayRefundClient;

    @BeforeEach
    void stubRazorpayOrderCreation() throws RazorpayException {
        IntegrationTestConfiguration.stubRazorpayOrderCreation(razorpayClient);
    }

    @Autowired
    private BookingService bookingService;

    @Autowired
    private EventRepository eventRepository;

    @Autowired
    private SeatRepository seatRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private PaymentRepository paymentRepository;

    @Autowired
    private UserRepository userRepository;

    @PersistenceContext
    private EntityManager entityManager;

    // Stores the event ID so cleanup can identify this test's data
    private Long eventId;
    private String cancellationRaceUserId;


    @Test
    void onlyOneUserCanBookTheSameSeatConcurrently() throws Exception {

        // Create committed test data that both threads can access
        Event event = new Event();

        event.setTitle("Concurrency Test " + UUID.randomUUID());
        event.setDescription("Testing concurrent seat booking");
        event.setLocation("Chennai");
        event.setEventDate(LocalDateTime.now().plusDays(10));
        event.setTotalTickets(100);
        event.setAvailableTickets(100);
        event.setTicketPrice(new BigDecimal("500"));

        Event savedEvent = eventRepository.save(event);

        // Store the event ID for cleanup after the test
        eventId = savedEvent.getId();


        // Create the shared seat both users will attempt to book
        Seat seat = new Seat();

        seat.setEvent(savedEvent);
        seat.setSeatNumber("A1");
        seat.setStatus(SeatStatus.AVAILABLE);

        seatRepository.save(seat);


        // Ensure both threads begin their booking attempt together
        CyclicBarrier barrier = new CyclicBarrier(2);

        // Each booking runs on its own thread and transaction
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {

            Future<Throwable> userA = executor.submit(() ->
                    attemptBooking(barrier, savedEvent.getId(), "user-a"));

            Future<Throwable> userB = executor.submit(() ->
                    attemptBooking(barrier, savedEvent.getId(), "user-b"));


            // A null result means success; an exception means rejection
            Throwable resultA = userA.get();
            Throwable resultB = userB.get();


            // Exactly one request must succeed
            assertTrue(
                    (resultA == null) ^ (resultB == null),
                    "Exactly one user should successfully book seat A1"
            );


            // Identify the request that lost the race
            Throwable losingResult = resultA == null ? resultB : resultA;

            // Confirm the loser was rejected by booking validation
            assertInstanceOf(BookingException.class, losingResult);


            // Read the final committed state in a fresh transaction
            TransactionTemplate transaction =
                    new TransactionTemplate(transactionManager);

            transaction.executeWithoutResult(status -> {

                Event finalEvent = eventRepository
                        .findById(savedEvent.getId())
                        .orElseThrow();

                Seat finalSeat = seatRepository
                        .findByEventIdAndSeatNumber(
                                savedEvent.getId(), "A1")
                        .orElseThrow();


                // Only the winning booking should consume a ticket
                assertEquals(99, finalEvent.getAvailableTickets());

                // The seat must belong to the winning pending booking
                assertEquals(SeatStatus.HELD, finalSeat.getStatus());
                assertNotNull(finalSeat.getBooking());
            });

        } finally {

            // Stop accepting new tasks
            executor.shutdown();

            // Wait for worker threads to finish before cleanup starts
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        }
    }
    
    @Test
    void onlyOneConcurrentCancellationCanInitiateRefund() throws Exception {
        cancellationRaceUserId = "cancel-race-" + UUID.randomUUID();
        String refundKey = "refund_" + UUID.randomUUID();
        Long bookingId = new TransactionTemplate(transactionManager)
                .execute(status -> {
                    User user = new User();
                    user.setKeycloakId(cancellationRaceUserId);
                    user.setName("Cancellation Race User");
                    user.setEmail(cancellationRaceUserId + "@example.com");
                    user.setPassword("unused");
                    user.setRole("USER");
                    User savedUser = userRepository.save(user);

                    Event event = new Event();
                    event.setTitle("Cancellation Race " + UUID.randomUUID());
                    event.setDescription("Concurrent cancellation integration test");
                    event.setLocation("Chennai");
                    event.setEventDate(LocalDateTime.now().plusDays(10));
                    event.setTotalTickets(10);
                    event.setAvailableTickets(9);
                    event.setTicketPrice(new BigDecimal("40.00"));
                    Event savedEvent = eventRepository.save(event);
                    eventId = savedEvent.getId();

                    Booking booking = new Booking();
                    booking.setUser(savedUser);
                    booking.setEvent(savedEvent);
                    booking.setQuantity(1);
                    booking.setSelectedSeats(List.of("A1"));
                    booking.setStatus(BookingStatus.CONFIRMED);
                    booking.setBookingDate(LocalDateTime.now());
                    Booking savedBooking = bookingRepository.save(booking);

                    Payment payment = new Payment();
                    payment.setBooking(savedBooking);
                    payment.setAmount(new BigDecimal("40.00"));
                    payment.setStatus(PaymentStatus.SUCCESS);
                    payment.setProvider("RAZORPAY");
                    payment.setProviderPaymentId("pay_cancel_race_test");
                    payment.setRefundIdempotencyKey(refundKey);
                    paymentRepository.save(payment);

                    Seat seat = new Seat();
                    seat.setEvent(savedEvent);
                    seat.setBooking(savedBooking);
                    seat.setSeatNumber("A1");
                    seat.setStatus(SeatStatus.BOOKED);
                    seatRepository.save(seat);

                    return savedBooking.getId();
                });

        AtomicInteger refundClientCallCount = new AtomicInteger();
        when(razorpayRefundClient.createRefund(any(RefundRequest.class)))
                .thenAnswer(invocation -> {
                    refundClientCallCount.incrementAndGet();
                    RefundRequest request = invocation.getArgument(0);
                    assertEquals("pay_cancel_race_test", request.providerPaymentId());
                    assertEquals(new BigDecimal("40.00"), request.amount());
                    assertEquals(refundKey, request.refundIdempotencyKey());
                    return new RazorpayRefundResult(
                            "rfnd_cancel_race_test", RefundStatus.PENDING);
                });

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Future<Throwable> requestA = executor.submit(() -> attemptCancellation(
                    ready, start, bookingId, cancellationRaceUserId));
            Future<Throwable> requestB = executor.submit(() -> attemptCancellation(
                    ready, start, bookingId, cancellationRaceUserId));

            assertTrue(ready.await(10, TimeUnit.SECONDS),
                    "Both cancellation requests should be ready before release");
            start.countDown();

            Throwable resultA = requestA.get(15, TimeUnit.SECONDS);
            Throwable resultB = requestB.get(15, TimeUnit.SECONDS);

            assertTrue((resultA == null) ^ (resultB == null),
                    "Exactly one cancellation request should succeed");
            Throwable rejectedResult = resultA == null ? resultB : resultA;
            assertInstanceOf(BookingException.class, rejectedResult);
            assertEquals(
                    "Only confirmed bookings can be cancelled",
                    rejectedResult.getMessage());
            assertEquals(1, refundClientCallCount.get(),
                    "Only the successful cancellation should call Razorpay");

            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                Booking finalBooking = bookingRepository.findById(bookingId)
                        .orElseThrow();
                Payment finalPayment = paymentRepository.findByBookingId(bookingId)
                        .orElseThrow();
                Event finalEvent = eventRepository.findById(eventId).orElseThrow();
                Seat finalSeat = seatRepository
                        .findByEventIdAndSeatNumber(eventId, "A1")
                        .orElseThrow();

                assertEquals(BookingStatus.CANCELLATION_PENDING, finalBooking.getStatus());
                assertEquals(PaymentStatus.SUCCESS, finalPayment.getStatus());
                assertEquals(RefundStatus.PENDING, finalPayment.getRefundStatus());
                assertEquals("rfnd_cancel_race_test", finalPayment.getProviderRefundId());
                assertEquals(refundKey, finalPayment.getRefundIdempotencyKey());
                assertEquals(9, finalEvent.getAvailableTickets());
                assertEquals(SeatStatus.BOOKED, finalSeat.getStatus());
                assertEquals(bookingId, finalSeat.getBooking().getId());
            });
        } finally {
            start.countDown();
            executor.shutdown();
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        }
    }

@Test
void confirmationAndExpirationCannotProcessSameBookingConcurrently() throws Exception {

    // Create a dedicated identity for the booking owner
    Jwt jwt = Jwt.withTokenValue("test-token-expiry-race")
            .header("alg", "none")
            .subject("expiry-race-user")
            .claim("preferred_username", "expiry-race-user")
            .claim("email", "expiry-race@example.com")
            .build();

    SecurityContextHolder.getContext().setAuthentication(
            new JwtAuthenticationToken(jwt));

    TransactionTemplate transaction =
            new TransactionTemplate(transactionManager);

    Long bookingId;

    try {
        // Create and commit all initial test data in one transaction
        bookingId = transaction.execute(status -> {

            // Create the event
            Event event = new Event();
            event.setTitle("Payment Expiry Race " + UUID.randomUUID());
            event.setDescription("Testing confirmation versus expiration");
            event.setLocation("Chennai");
            event.setEventDate(LocalDateTime.now().plusDays(10));
            event.setTotalTickets(100);
            event.setAvailableTickets(100);
            event.setTicketPrice(new BigDecimal("500"));

            Event savedEvent = eventRepository.save(event);
            eventId = savedEvent.getId();

            // Create one available seat
            Seat seat = new Seat();
            seat.setEvent(savedEvent);
            seat.setSeatNumber("A1");
            seat.setStatus(SeatStatus.AVAILABLE);
            seatRepository.save(seat);

            // Create a pending booking
            BookingCreateRequest request = new BookingCreateRequest();
            request.setEventId(savedEvent.getId());
            request.setQuantity(1);
            request.setSelectedSeats(List.of("A1"));

            var response = bookingService.createBooking(request);

            Booking booking = bookingRepository.findById(response.getId())
                    .orElseThrow();
            // Make the booking eligible for expiration
            booking.setExpiresAt(LocalDateTime.now().minusMinutes(1));
            bookingRepository.save(booking);

            return response.getId();
        });

    } finally {
        // Clear authentication from the main test thread
        SecurityContextHolder.clearContext();
    }

    // Both operations will start at approximately the same time
    CyclicBarrier barrier = new CyclicBarrier(2);

    // Run confirmation and expiration on separate threads
    ExecutorService executor = Executors.newFixedThreadPool(2);

    try {
        // Thread 1 attempts to confirm the booking
        Future<Throwable> confirmation = executor.submit(
                () -> attemptConfirmation(barrier, bookingId));

        // Thread 2 attempts to expire the booking
        Future<Throwable> expiration = executor.submit(
                () -> attemptExpiration(barrier));

        // Wait for both operations to finish
        Throwable confirmationResult = confirmation.get(10, TimeUnit.SECONDS);
        Throwable expirationResult = expiration.get(10, TimeUnit.SECONDS);

        // Expiration should complete without unexpected errors
        assertNull(expirationResult,
                "Expiration should not produce an unexpected error");

        // Confirmation either succeeds or finds that expiration won
        assertTrue(
                confirmationResult == null ||
                confirmationResult instanceof BookingException,
                "Confirmation should succeed or be rejected because the booking was cancelled"
        );

        // Verify the final committed database state
        TransactionTemplate verification =
                new TransactionTemplate(transactionManager);

        verification.executeWithoutResult(status -> {

            Booking finalBooking = bookingRepository.findById(bookingId)
                    .orElseThrow();

            Payment finalPayment = paymentRepository
                    .findByBookingId(bookingId)
                    .orElseThrow();

            Event finalEvent = eventRepository.findById(eventId)
                    .orElseThrow();

            Seat finalSeat = seatRepository
                    .findByEventIdAndSeatNumber(eventId, "A1")
                    .orElseThrow();

            // Case 1: Confirmation won the race
            if (finalBooking.getStatus() == BookingStatus.CONFIRMED) {

                assertNull(confirmationResult,
                        "Confirmation should have succeeded");

                assertEquals(PaymentStatus.SUCCESS, finalPayment.getStatus());
                assertEquals(SeatStatus.BOOKED, finalSeat.getStatus());
                assertEquals(99, finalEvent.getAvailableTickets());

            } else {

                // Case 2: Expiration won the race
                assertEquals(BookingStatus.CANCELLED, finalBooking.getStatus());

                assertEquals(PaymentStatus.FAILED, finalPayment.getStatus());
                assertEquals(SeatStatus.AVAILABLE, finalSeat.getStatus());
                assertNull(finalSeat.getBooking());
                assertEquals(100, finalEvent.getAvailableTickets());
            }
        });

    } finally {
        // Stop accepting new tasks
        executor.shutdown();

        // Wait for worker threads to finish before cleanup
        if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
            executor.shutdownNow();
            executor.awaitTermination(5, TimeUnit.SECONDS);
        }
    }
}



    private Throwable attemptCancellation(
            CountDownLatch ready,
            CountDownLatch start,
            Long bookingId,
            String keycloakId) {
        try {
            Jwt jwt = Jwt.withTokenValue("cancel-race-token-" + UUID.randomUUID())
                    .header("alg", "none")
                    .subject(keycloakId)
                    .claim("preferred_username", "cancel-race-user")
                    .claim("email", keycloakId + "@example.com")
                    .build();
            SecurityContextHolder.getContext().setAuthentication(
                    new JwtAuthenticationToken(jwt));

            ready.countDown();
            if (!start.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException(
                        "Timed out waiting for concurrent cancellation start");
            }

            bookingService.cancelBooking(bookingId);
            return null;
        } catch (Exception exception) {
            return exception;
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private Throwable attemptBooking(
            CyclicBarrier barrier,
            Long eventId,
            String username) {

        try {

            // Give this thread its own authenticated test identity
            Jwt jwt = Jwt.withTokenValue("test-token-" + username)
                    .header("alg", "none")
                    .subject("concurrency-" + username)
                    .claim("preferred_username", username)
                    .claim("email", username + "@example.com")
                    .build();


            SecurityContextHolder.getContext().setAuthentication(
                    new JwtAuthenticationToken(jwt));


            // Wait until both threads are ready to attempt booking
            barrier.await();


            BookingCreateRequest request = new BookingCreateRequest();

            request.setEventId(eventId);
            request.setQuantity(1);
            request.setSelectedSeats(List.of("A1"));


            // Execute the actual transactional booking workflow
            bookingService.createBooking(request);

            return null; // This request succeeded

        } catch (Exception exception) {

            return exception; // This request was rejected or failed

        } finally {

            // Security context is thread-local; clear it for this worker
            SecurityContextHolder.clearContext();
        }
    }
private Throwable attemptConfirmation(
        CyclicBarrier barrier, Long bookingId) {

    try {
        Jwt jwt = Jwt.withTokenValue("test-token-expiry-race")
                .header("alg", "none")
                .subject("expiry-race-user")
                .claim("preferred_username", "expiry-race-user")
                .claim("email", "expiry-race@example.com")
                .build();

        SecurityContextHolder.getContext().setAuthentication(
                new JwtAuthenticationToken(jwt));

        barrier.await();

        // Pass the new verification DTO.
        // The expired-booking check should reject this before payment verification.
        PaymentVerificationRequest request = new PaymentVerificationRequest();

        bookingService.confirmPayment(bookingId, request);

        return null;
    } catch (Exception exception) {
        return exception;
    } finally {
        SecurityContextHolder.clearContext();
    }
}

// Thread 2: Attempts to expire pending bookings
private Throwable attemptExpiration(CyclicBarrier barrier) {
    try {
        barrier.await();

        bookingService.expirePendingBookings();

        return null;
    } catch (Exception exception) {
        return exception;
    }
}


    @AfterEach
    void cleanupTestData() {

        // Run cleanup in a transaction because EntityManager operations need one
        TransactionTemplate transaction =
                new TransactionTemplate(transactionManager);

        transaction.executeWithoutResult(status -> {

            // Nothing to clean if event creation failed
            if (eventId == null) {
                return;
            }


            // 1. Delete payments belonging to this event's bookings
            List<Payment> payments = entityManager.createQuery(
                    "SELECT p FROM Payment p WHERE p.booking.event.id = :eventId",
                    Payment.class
            ).setParameter("eventId", eventId).getResultList();

            payments.forEach(entityManager::remove);
            entityManager.flush();


            // 2. Delete seats belonging to this event
            List<Seat> seats = entityManager.createQuery(
                    "SELECT s FROM Seat s WHERE s.event.id = :eventId",
                    Seat.class
            ).setParameter("eventId", eventId).getResultList();

            seats.forEach(entityManager::remove);
            entityManager.flush();


            // 3. Delete bookings
            // Hibernate also removes their selected-seat collection rows
            List<Booking> bookings = entityManager.createQuery(
                    "SELECT b FROM Booking b WHERE b.event.id = :eventId",
                    Booking.class
            ).setParameter("eventId", eventId).getResultList();

            bookings.forEach(entityManager::remove);
            entityManager.flush();


            // 4. Delete the event
            Event event = entityManager.find(Event.class, eventId);

            if (event != null) {
                entityManager.remove(event);
            }

            entityManager.flush();


            // 5. Delete only our test users if they have no other bookings
            List<String> userIds = new ArrayList<>(List.of(
                    "concurrency-user-a",
                    "concurrency-user-b",
                    "expiry-race-user"));
            if (cancellationRaceUserId != null) {
                userIds.add(cancellationRaceUserId);
            }

            List<User> users = entityManager.createQuery(
                    "SELECT u FROM User u WHERE u.keycloakId IN :ids",
                    User.class
            ).setParameter("ids", userIds).getResultList();


            for (User user : users) {

                Long bookingCount = entityManager.createQuery(
                        "SELECT COUNT(b) FROM Booking b WHERE b.user = :user",
                        Long.class
                ).setParameter("user", user).getSingleResult();


                if (bookingCount == 0) {
                    entityManager.remove(user);
                }
            }

            entityManager.flush();

            // Reset the stored ID after successful cleanup
            eventId = null;
            cancellationRaceUserId = null;
        });
    }
}
