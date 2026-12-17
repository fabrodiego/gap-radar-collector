-- Uso da cota do JSearch (plano grátis: 200 pedidos por mês). Antes ficava num arquivo dentro do container e
-- zerava a cada deploy. Uma linha só (id = 1).
CREATE TABLE jsearch_uso (
  id INT PRIMARY KEY,
  mes TEXT NOT NULL,
  pedidos INT NOT NULL,
  ultimo_dia TEXT NOT NULL
);
