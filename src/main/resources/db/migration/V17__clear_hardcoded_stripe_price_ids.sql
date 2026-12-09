-- V14 stored the original developer's Stripe test price ids, which do not exist
-- in anyone else's Stripe account. Price ids now come from configuration
-- (STRIPE_PRICE_PRO, STRIPE_PRICE_ENTERPRISE) and are applied at startup.
UPDATE plans
SET stripe_price_id = NULL
WHERE stripe_price_id IN ('price_1UC34A08lku2TCkghuSf8nsz', 'price_1UC36y08lku2TCkgFouAVTMD');