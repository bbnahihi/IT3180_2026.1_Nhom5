-- Only the disposable browser database gets a one-day motorcycle registration.
USE bluemoon;
INSERT INTO vehicles (apartment_id, vehicle_type, license_plate, registered_by, registered_from)
SELECT a.id, 'MOTORCYCLE', '98QA-29104', u.id, '2026-12-31'
FROM apartments a JOIN app_users u ON u.username = 'admin'
WHERE a.code = 'B809';
