-- Item #66: selos de data dos resultados do motor. Cadeia de hashes (SHA-256) append-only: a chave primária impede duas gravações com a mesma sequência
-- e o gatilho bloqueia UPDATE e DELETE, então um selo gravado não muda.
CREATE TABLE engine_seals (
    seq          BIGINT       PRIMARY KEY,
    kind         VARCHAR(32)  NOT NULL,
    sealed_at    VARCHAR(40)  NOT NULL,
    payload_hash CHAR(64)     NOT NULL,
    prev_hash    CHAR(64)     NOT NULL,
    hash         CHAR(64)     NOT NULL UNIQUE
);

CREATE FUNCTION engine_seals_immutable() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'engine_seals é append-only: selo não se altera nem se apaga';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER engine_seals_no_update BEFORE UPDATE OR DELETE ON engine_seals FOR EACH ROW EXECUTE FUNCTION engine_seals_immutable();
