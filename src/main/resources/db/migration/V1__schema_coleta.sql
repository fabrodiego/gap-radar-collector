CREATE TABLE vaga (
  id TEXT PRIMARY KEY,
  fonte TEXT NOT NULL,
  titulo TEXT NOT NULL,
  empresa TEXT,
  cidade TEXT,
  uf TEXT,
  modelo TEXT,
  url TEXT NOT NULL,
  descricao TEXT,
  publicada_em BIGINT,
  coletada_em BIGINT NOT NULL,
  obrigatorias TEXT,
  desejaveis TEXT,
  segmento TEXT NOT NULL,
  chave TEXT,
  tambem_em TEXT,
  aberta BOOLEAN NOT NULL DEFAULT TRUE,
  encerrada_em BIGINT,
  conferida_em BIGINT
);

CREATE INDEX idx_vaga_segmento ON vaga (segmento);
CREATE INDEX idx_vaga_chave ON vaga (chave);

CREATE TABLE execucao (
  id BIGSERIAL PRIMARY KEY,
  inicio BIGINT,
  fim BIGINT,
  origem TEXT,
  novas INT,
  verificadas INT,
  encerradas INT,
  erros TEXT
);
