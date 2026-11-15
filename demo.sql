
--  Демонстрационный сценарий мини-СУБД (лабораторная работа №2)
--  Запуск:  minidb> \i demo.sql
--           или из командной строки:  run.bat -s demo.sql
--  Сценарий можно выполнять повторно: таблицы пересоздаются.


-- ---------- структура данных: две таблицы, связанные по ключу ----------
DROP TABLE IF EXISTS sales;
DROP TABLE IF EXISTS cars;

CREATE TABLE cars (
    id       INT PRIMARY KEY,
    brand    VARCHAR(50) NOT NULL,
    model    VARCHAR(50),
    price    DOUBLE,
    produced DATE,
    available BOOLEAN
);

CREATE TABLE sales (
    id        INT PRIMARY KEY,
    car_id    INT NOT NULL REFERENCES cars(id),
    buyer     VARCHAR(100),
    sale_date DATE,
    price     DOUBLE
);

/* вставка нескольких записей одной командой*/
INSERT INTO cars VALUES
    (1, 'Toyota', 'Camry', 25000.0, '2023-04-12', TRUE),
    (2, 'BMW', '320i', 41000.0, '2024-02-01', TRUE),
    (3, 'Lada', 'Vesta', 12000.0, '2022-09-30', FALSE),
    (4, 'Audi', 'A6', 52000.0, '2024-05-17', TRUE),
    (5, 'Kia', 'Rio', 18500.0, '2023-11-05', TRUE);

/*вставка с указанием только части столбцов
незаданные необязательные столбцы получают значения по умолчанию*/
INSERT INTO cars (id, brand, model) VALUES (6, 'Skoda', 'Octavia');

INSERT INTO sales (id, car_id, buyer, sale_date, price) VALUES
    (1, 1, 'Иванов И.И.', '2024-03-15', 24500.0),
    (2, 4, 'Петров П.П.', '2024-06-02', 51000.0);

-- ---------- выборка ----------
SELECT * FROM cars;
SELECT brand, model, price FROM cars WHERE price > 20000.0;
SELECT COUNT(*) FROM cars WHERE available = TRUE;
SELECT * FROM sales WHERE car_id = 4;

-- ---------- изменение и удаление ----------
UPDATE cars SET price = 30000.0 WHERE id = 2;
SELECT id, brand, price FROM cars WHERE id = 2;
DELETE FROM cars WHERE brand = 'Kia';
SELECT COUNT(*) FROM cars;

/* индексы и оптимизация выборки */
CREATE INDEX idx_cars_brand ON cars (brand);
CREATE INDEX idx_cars_price ON cars (price) USING TREE;

EXPLAIN SELECT COUNT(*) FROM cars WHERE brand = 'BMW';
SELECT * FROM cars WHERE brand = 'BMW';

EXPLAIN SELECT * FROM cars WHERE price > 40000.0;
SELECT * FROM cars WHERE price > 40000.0;

/*запрос по неиндексированному столбцу: полный просмотр таблицы*/
EXPLAIN SELECT COUNT(*) FROM cars WHERE model = 'Camry';

/*демонстрация ограничений целостности 
каждый из следующих запросов завершится ошибкой, данные не изменятся */

-- 1. дублирование первичного ключа
INSERT INTO cars VALUES (1, 'Lada', 'Granta', 9000.0, '2024-01-01', TRUE);

-- 2. несовпадение типа значения
INSERT INTO cars VALUES (10, 'Lada', 'Granta', 'недорого', '2024-01-01', TRUE);

-- 3. обязательный столбец не задан
INSERT INTO cars (id) VALUES (11);

-- 4. внешний ключ ссылается на несуществующую запись
INSERT INTO sales (id, car_id) VALUES (3, 999);

-- 5. удаление записи, на которую ссылаются
DELETE FROM cars WHERE id = 4;

-- 6. удаление таблицы, на которую ссылаются
DROP TABLE cars;

/*итоговое состояние*/
SELECT * FROM cars;
SELECT * FROM sales;
