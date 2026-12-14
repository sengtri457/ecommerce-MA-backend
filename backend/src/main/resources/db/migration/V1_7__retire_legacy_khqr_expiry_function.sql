-- Retire legacy V1_1 expiry function so Spring Boot PaymentExpiryWorker is the single authoritative expiry mechanism.
DROP FUNCTION IF EXISTS fn_release_expired_khqr_orders();
