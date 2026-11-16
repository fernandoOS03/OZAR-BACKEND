-- Los códigos de viaje tienen 10 caracteres generados por CodigoViajeGenerator.
ALTER TABLE participantes
    ALTER COLUMN codigo_viaje TYPE VARCHAR(10);
