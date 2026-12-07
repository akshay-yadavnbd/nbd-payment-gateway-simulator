-- Allow multiple API keys per merchant.
ALTER TABLE merchant_api_keys
DROP CONSTRAINT uq_api_key_merchant;

-- Store a safe, non-secret identifier for dashboard display.
-- Existing keys will have NULL because their original plaintext
-- values cannot be recovered from their hashes.
ALTER TABLE merchant_api_keys
ADD COLUMN key_prefix VARCHAR(24);

-- Optional expiry and revocation timestamps.
-- NULL expiry and revocation preserve existing keys as valid.
ALTER TABLE merchant_api_keys
ADD COLUMN expires_at TIMESTAMPTZ,
ADD COLUMN revoked_at TIMESTAMPTZ,
ADD COLUMN last_used_at TIMESTAMPTZ;

-- Index for retrieving a merchant's keys efficiently.
CREATE INDEX idx_merchant_api_keys_merchant_id
ON merchant_api_keys(merchant_id);
