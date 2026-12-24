-- Two columns still stored a clock reading without its time zone. Make them moments, like every other time.
--
-- No USING clause on purpose: PostgreSQL then reads each old value in the session's time zone.
-- The app's JDBC driver sets that to the server's (JVM's) time zone, and Flyway runs on the app's
-- connection, so old values are read in the same zone the app wrote them in and keep their moment.
ALTER TABLE outbox_messages ALTER COLUMN created_at TYPE TIMESTAMP WITH TIME ZONE;
ALTER TABLE extracted_data ALTER COLUMN updated_at TYPE TIMESTAMP WITH TIME ZONE;
