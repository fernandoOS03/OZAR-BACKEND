-- V1__init_master.sql
-- Schema master (public): Tablas globales del sistema

CREATE TABLE IF NOT EXISTS usuarios (
    user_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    nombre VARCHAR(100),
    email VARCHAR(100) NOT NULL UNIQUE,
    password VARCHAR(255) NOT NULL,
    rol VARCHAR(30),
    pais VARCHAR(100),
    estado INTEGER
);
