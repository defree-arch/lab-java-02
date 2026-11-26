# Лабораторная работа № 2. Упрощённая система управления базами данных на Java

**Тема:** разработка упрощённой СУБД (аналога «мини-SQLite») с файловым хранением
данных, разбором SQL-подобных запросов и индексами, ускоряющими выборку.

**Авторы (команда из двух человек):**

| Участник | Зона ответственности |
|---|---|
| Полунин Алексей | язык запросов и ядро: `query/`, `type/`, `core/`, `exception/`, `cli/` |
| Корочкин Андрей | хранение, индексы и тесты: `storage/`, `dao/`, `index/`, `selftest/`, `bench/`, `.bat`-скрипты, `readme.md` |

Подробное распределение работы, совместные задачи и контракты между модулями — в разделе 5.

**Состав проекта**

| Файл / каталог | Назначение | Ответственный |
|---|---|---|
| `src/minidb/` | исходный код (80 файлов `.java`, ~9300 строк, 518 комментариев Javadoc) | по пакетам, см. п. 2.1 |
| `compile.bat` | сборка проекта (`javac`) | Корочкин |
| `run.bat` | запуск консольной оболочки СУБД | Корочкин |
| `run-tests.bat` | запуск самотестов (15 проверок) | Корочкин |
| `run-bench.bat` | замеры производительности | Корочкин |
| `find-java.bat` | поиск установленного JDK (вызывается из остальных сценариев) | Корочкин |
| `demo.sql` | демонстрационный сценарий работы с базой | Полунин |
| `data/` | файлы базы данных (создаются при первом запуске) | Корочкин (формат файлов) |

Быстрый старт (Windows):

```bat
compile.bat            :: сборка
run.bat                :: запуск оболочки, база создаётся в каталоге data
run-tests.bat          :: 15 проверок, включая восстановление после сбоя
run-bench.bat          :: замеры производительности (?40 с)
```

Быстрый старт (любая ОС, только JDK 8+):

```bash
javac -encoding UTF-8 -d build/classes $(find src -name '*.java')
java -cp build/classes minidb.Main                        # интерактивная оболочка
java -cp build/classes minidb.Main -s demo.sql            # выполнить сценарий
java -cp build/classes minidb.selftest.SelfTests          # самотесты
java -cp build/classes minidb.bench.PerformanceBenchmark  # замеры
```

---

## 1. Что реализовано

### 1.1. Соответствие заданию

| Требование | Реализация |
|---|---|
| Структура хранения из ? 2 таблиц, связанных по ключу | таблицы `cars` и `sales`; `sales.car_id` — внешний ключ на `cars.id`, ссылочная целостность проверяется на вставке, изменении и удалении |
| Типы данных: целое, вещественное, строка, дата, логическое | `INT`, `DOUBLE`, `VARCHAR`, `DATE`, `BOOLEAN` (классы `IntValue`, `DoubleValue`, `StringValue`, `DateValue`, `BooleanValue`) |
| Сериализация, хранение в файлах, загрузка при запуске | журналы таблиц `data/<таблица>.dat`, каталог `data/catalog.db`, файлы индексов `data/index/<имя>.idx`; всё читается при старте (`Database.open()`) |
| Консольный интерфейс | `ConsoleShell`: приглашение `minidb>`, многострочные запросы, табличный вывод, служебные команды `\h`, `\dt`, `\d`, `\di`, `\i`, `\save`, `\compact`, `\reindex`, `\sync`, `\timing`, `\q` |
| Вставка одной или нескольких записей с проверкой уникальности первичного ключа | `INSERT ... VALUES (...), (...)`; уникальность проверяется по индексу первичного ключа, нарушение — ошибка `DuplicateKeyException` |
| Обновление записей по условию | `UPDATE ... SET ... WHERE ...`, проверка типов, внешних ключей и ссылок на изменяемые значения |
| Удаление записей по условию | `DELETE FROM ... WHERE ...`, запрет удаления записи, на которую ссылаются |
| Вывод результата в табличном виде | `TablePrinter`: псевдографика, выравнивание чисел по правому краю, число строк и время выполнения |
| Разбор SQL-подобного языка | `INSERT INTO`, `SELECT`, `UPDATE`, `DELETE`, `CREATE TABLE`, `DROP TABLE`, а также `CREATE INDEX`, `DROP INDEX`, `EXPLAIN`, `IF [NOT] EXISTS`, `COUNT(*)`, `LIMIT`, условия с `AND`/`OR`/`NOT` и скобками |
| Индексы, сохраняемые на диск и восстанавливаемые при запуске | `CREATE INDEX idx ON table (col) [USING HASH \| TREE]`; индекс записывается в свой файл и загружается при старте, при отсутствии или повреждении файла пересобирается по данным |
| Оптимизация `SELECT` по индексированному столбцу | планировщик `Planner` заменяет полный просмотр таблицы доступом по индексу (`IndexScanPlan`); команда `EXPLAIN` показывает выбранный план |
| Надёжность: восстановление после некорректного завершения | каждый блок журнала снабжён длиной и контрольной суммой CRC32; при загрузке оборванный хвост отбрасывается, файл обрезается до последней целой записи; каталог и индексы записываются атомарно (временный файл + переименование), после каждого изменяющего запроса выполняется `fsync` |
| ООП, паттерны, Javadoc | пакетная архитектура, интерфейсы-репозитории, итераторы, стратегии доступа, фабрики, исключения предметной области; Javadoc на русском языке у всех открытых классов и методов |

### 1.2. Предметная область и схема данных

Демонстрационная схема создаётся автоматически при первом запуске
(и полностью воспроизводится сценарием `demo.sql`):

```sql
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
    car_id    INT NOT NULL REFERENCES cars(id),   -- связь таблиц по ключу
    buyer     VARCHAR(100),
    sale_date DATE,
    price     DOUBLE
);
```

```mermaid
erDiagram
    CARS ||--o{ SALES : "car_id ? id"
    CARS {
        int     id        PK
        varchar brand
        varchar model
        double  price
        date    produced
        boolean available
    }
    SALES {
        int     id        PK
        int     car_id    FK
        varchar buyer
        date    sale_date
        double  price
    }
```

`cars.id` — первичный ключ, `sales.car_id` — внешний ключ. Для обоих
автоматически создаются служебные индексы (`cars__pk`, `sales__pk`,
`sales__car_id__fk`): первый обеспечивает O(1) проверку уникальности
первичного ключа, второй — быструю проверку ссылочной целостности.

---

## 2. Архитектура системы

### 2.1. Модули (пакеты)

| Пакет | Ответственность | Ключевые классы | Ответственный |
|---|---|---|---|
| `minidb` | точка входа, разбор параметров командной строки | `Main` | Полунин |
| `minidb.cli` | консольный интерфейс, форматирование таблиц | `ConsoleShell`, `TablePrinter` | Полунин |
| `minidb.core` | модель базы данных: каталог, таблицы, схемы, записи | `Database`, `Table`, `Catalog`, `Schema`, `Column`, `Row` | Полунин (интеграция `Table` с хранилищем и индексами — совместно) |
| `minidb.type` | система типов: значения, сравнение, приведение, разбор литералов | `Value`, `ValueType`, `IntValue`, ..., `ValueParser` | Полунин |
| `minidb.index` | индексы: структуры данных, сопровождение, сохранение | `Index`, `HashIndex`, `TreeIndex`, `IndexManager`, `IndexFactory` | Корочкин |
| `minidb.storage` | файловый уровень: кодирование, журнал с CRC, атомарная запись | `RecordFile`, `ValueCodec`, `CatalogStore`, `AtomicFiles` | Корочкин |
| `minidb.query` | язык запросов: лексер, парсер, условия, планы, исполнитель | `Lexer`, `Parser`, `QueryExecutor`, `Planner`, `QueryResult` | Полунин (`Planner` — совместно) |
| `minidb.query.ast` | синтаксическое дерево запроса | `Statement`, `SelectStatement`, `Expression`, `Literal`, ... | Полунин |
| `minidb.query.predicate` | условия отбора, готовые к вычислению | `Predicate`, `FieldPredicate`, `LogicalPredicate`, `Predicates` | Полунин |
| `minidb.query.plan` | планы доступа к данным | `ScanPlan`, `FullScanPlan`, `IndexScanPlan`, `Planner` | Полунин + Корочкин (совместно) |
| `minidb.dao` | интерфейсы доступа к данным | `RecordRepository`, `SchemaRepository`, `IndexRepository` | Корочкин (контракты согласуются с Полуниным) |
| `minidb.exception` | иерархия исключений СУБД | `DbException`, `ParseException`, `DuplicateKeyException`, ... | Полунин |
| `minidb.selftest` | самотесты | `SelfTests` | Корочкин (сценарии для языка запросов и ядра — Полунин) |
| `minidb.bench` | замеры производительности | `PerformanceBenchmark` | Корочкин |

### 2.2. Диаграмма классов

```mermaid
classDiagram
    direction TB

    class Main {
        +main(String[] args)
    }

    class ConsoleShell {
        -Database database
        -QueryExecutor executor
        +runInteractive()
        +runScript(Path)
        +executeStatement(String) boolean
    }

    class QueryExecutor {
        -Database database
        -Planner planner
        +execute(String) QueryResult
        +execute(Statement) QueryResult
        -insert(InsertStatement)
        -select(SelectStatement)
        -update(UpdateStatement)
        -delete(DeleteStatement)
    }

    class Lexer {
        +tokenize() List~Token~
    }
    class Parser {
        +parseStatement() Statement
        +parseAll() List~Statement~
    }

    class Planner {
        +plan(Table, Predicate) ScanPlan
        +explain(Table, Predicate) List~String~
    }

    class ScanPlan {
        <<interface>>
        +open() Iterator~Row~
        +description() String
    }
    class FullScanPlan
    class IndexScanPlan {
        -Index index
        -Set~Integer~ primaryKeys
    }

    class Predicate {
        <<interface>>
        +test(Row) boolean
    }
    class FieldPredicate {
        -String column
        -Operator operator
        -Value value
    }
    class LogicalPredicate {
        +and() or() not() alwaysTrue()
        +conjuncts() List~FieldPredicate~
    }

    class Database {
        -Catalog catalog
        -Map~String,Table~ tables
        -IndexManager indexManager
        +open()
        +createTable(Schema)
        +dropTable(String)
        +createIndex(IndexDef)
        +childrenOf(String, String, Value) List~Row~
        +flush()
        +checkpoint()
        +close()
    }

    class Catalog {
        -Map~String,Schema~ schemas
        -Map~String,IndexDef~ indexes
    }

    class Table {
        -Schema schema
        -RecordFile file
        -LinkedHashMap~Integer,Row~ rows
        +insert(Row)
        +update(int, Row) Row
        +delete(int) boolean
        +iterator() Iterator~Row~
        +compact()
        +flush()
    }

    class Schema {
        -List~Column~ columns
        -int primaryKeyIndex
        +indexOf(String) int
    }
    class Column {
        -String name
        -ValueType type
        -boolean primaryKey
        -String referencedTable
    }
    class Row {
        -Value[] values
        -int primaryKey
        +with(int, Value) Row
    }

    class RecordFile {
        -Schema schema
        -FileChannel channel
        +load() LoadResult
        +appendInsert(Row)
        +appendUpdate(int, Row)
        +appendDelete(int)
        +compact(Collection~Row~)
        +force()
    }
    class AtomicFiles {
        <<utility>>
        +writeFramed(Path, int, byte[])
        +readFramed(Path, int) byte[]
        +crc32(byte[]) int
    }
    class CatalogStore {
        +save(Catalog)
        +load() Catalog
    }
    class ValueCodec {
        <<utility>>
        +writeValue(DataOutputStream, Value)
        +readValue(DataInputStream, ValueType) Value
        +writeRow(DataOutputStream, Row)
        +readRow(DataInputStream, Schema) Row
    }

    class IndexManager {
        -Map~String,Index~ byName
        +create(IndexDef, ValueType) Index
        +drop(String)
        +forColumn(String, String) Index
        +onInsert(Row)
        +onUpdate(Row, Row)
        +onDelete(Row)
        +loadAll(Collection) List~String~
        +saveAll()
        +validate(Index, RecordRepository) boolean
    }

    class Index {
        <<interface>>
        +put(Value, int)
        +remove(Value, int) boolean
        +lookup(Value) Set~Integer~
        +range(Value, boolean, Value, boolean) Set~Integer~
        +save(Path)
        +load(Path)
    }
    class AbstractIndex
    class HashIndex
    class TreeIndex
    class IndexFactory {
        <<factory>>
        +create(IndexDef, ValueType) Index
    }

    class Value {
        <<abstract>>
        +type() ValueType
        +compareTo(Value) int
        +literal() String
    }
    class NumericValue
    class IntValue
    class DoubleValue
    class StringValue
    class DateValue
    class BooleanValue
    class ValueType {
        <<enumeration>>
        INT
        DOUBLE
        STRING
        DATE
        BOOLEAN
        +common(ValueType) ValueType
        +coerce(Value) Value
    }

    class RecordRepository {
        <<interface>>
        +insert(Row)
        +update(int, Row) Row
        +delete(int) boolean
        +findById(int) Row
    }
    class IndexRepository {
        <<interface>>
        +forColumn(String, String) Index
        +create(IndexDef, ValueType) Index
    }
    class SchemaRepository {
        <<interface>>
        +createTable(Schema)
        +dropTable(String)
    }

    Main --> ConsoleShell
    ConsoleShell --> QueryExecutor
    QueryExecutor --> Lexer
    QueryExecutor --> Parser
    QueryExecutor --> Planner
    QueryExecutor --> Predicate
    QueryExecutor --> Database
    Planner --> ScanPlan
    Planner --> IndexRepository
    ScanPlan <|.. FullScanPlan
    ScanPlan <|.. IndexScanPlan
    IndexScanPlan --> Index
    Predicate <|.. FieldPredicate
    Predicate <|.. LogicalPredicate
    Database ..|> SchemaRepository
    Database --> Catalog
    Database --> IndexManager
    Database --> Table
    Table ..|> RecordRepository
    Table --> Schema
    Table --> Row
    Table --> RecordFile
    Table ..> IndexManager
    RecordFile --> ValueCodec
    RecordFile ..> AtomicFiles
    CatalogStore ..> AtomicFiles
    CatalogStore --> Catalog
    IndexManager ..|> IndexRepository
    IndexManager --> Index
    IndexManager --> Catalog
    IndexFactory ..> Index
    Index <|.. AbstractIndex
    AbstractIndex <|.. HashIndex
    AbstractIndex <|.. TreeIndex
    Row --> Value
    Schema --> Column
    Column --> ValueType
    Value <|-- NumericValue
    NumericValue <|-- IntValue
    NumericValue <|-- DoubleValue
    Value <|-- StringValue
    Value <|-- DateValue
    Value <|-- BooleanValue
```

Границы зон ответственности на диаграмме: **Полунин** — `Main`, `ConsoleShell`,
`QueryExecutor`, `Lexer`, `Parser`, `Planner` (разбор условий и выбор плана),
`ScanPlan`, `Predicate` и наследники, `Database`, `Catalog`, `Schema`, `Column`,
`Row`, `Table`, `Value` и наследники, `ValueType`, `SchemaRepository`;
**Корочкин** — `RecordFile`, `AtomicFiles`, `CatalogStore`, `ValueCodec`,
`IndexManager`, `Index`, `AbstractIndex`, `HashIndex`, `TreeIndex`,
`IndexFactory`, `RecordRepository`, `IndexRepository`. Связи, пересекающие
границу (`Table ? RecordFile`, `Table ..> IndexManager`, `Planner ? IndexRepository`,
`IndexScanPlan ? Index`), — это контракты между участниками (см. п. 5.4).

### 2.3. Диаграммы последовательностей

**Запуск СУБД и восстановление состояния после аварийного завершения**

```mermaid
sequenceDiagram
    autonumber
    participant User as Пользователь
    participant Main
    participant DB as Database
    participant CS as CatalogStore
    participant T as Table
    participant RF as RecordFile
    participant IM as IndexManager

    User->>Main: run.bat (или java minidb.Main)
    Main->>DB: new Database(каталог)
    Main->>DB: open()
    DB->>CS: load()
    CS-->>DB: каталог (схемы таблиц, описания индексов)
    loop для каждой таблицы каталога
        DB->>T: new Table(schema, ...)
        DB->>T: load()
        T->>RF: load()
        RF->>RF: читать блоки: длина + CRC32 + данные
        Note over RF: при обрыве файла — обрезать хвост,<br/>сообщить о потере байт
        RF-->>T: записи (INSERT/UPDATE/DELETE в порядке применения)
        T->>RF: openForAppend()
    end
    DB->>IM: loadAll(таблицы)
    loop для каждого описанного индекса
        IM->>IM: создать индекс, прочитать файл .idx
        alt файл отсутствует или повреждён
            IM->>IM: пересобрать индекс по данным таблицы
        else файл прочитан
            IM->>IM: проверить соответствие данным (validate)
        end
    end
    IM-->>DB: протокол восстановления
    DB-->>Main: база готова
    Main->>User: сведения о загрузке и список таблиц
```

**Выполнение `SELECT` с использованием индекса**

```mermaid
sequenceDiagram
    autonumber
    participant User as Пользователь
    participant CS as ConsoleShell
    participant QE as QueryExecutor
    participant P as Parser
    participant PB as Predicates
    participant PL as Planner
    participant ISP as IndexScanPlan
    participant IDX as TreeIndex
    participant T as Table

    User->>CS: SELECT * FROM cars WHERE price > 40000.0;
    CS->>QE: execute(sql)
    QE->>P: parseStatement()
    P-->>QE: SelectStatement (таблица, проекция, WHERE)
    QE->>PB: build(where, схема)
    PB-->>QE: FieldPredicate(price > 40000.0)
    QE->>PL: plan(table, predicate)
    PL->>PL: найти индекс по столбцу price<br/>и проверить поддержку оператора >
    PL->>ISP: new IndexScanPlan(table, index, predicate)
    ISP->>IDX: range(40000.0, false, null, false)
    IDX-->>ISP: набор первичных ключей (упорядочен по price)
    PL-->>QE: план доступа по индексу
    loop по найденным ключам
        ISP->>T: findById(ключ)
        T-->>ISP: Row
        ISP->>ISP: повторная проверка условия WHERE
    end
    ISP-->>QE: строки результата
    QE-->>CS: QueryResult (столбцы, строки, план, время)
    CS->>User: таблица + строка «план: доступ по индексу ...»
```

**Выполнение `INSERT` (проверки, журнал, индексы, сброс на диск)**

```mermaid
sequenceDiagram
    autonumber
    participant QE as QueryExecutor
    participant T as Table
    participant IM as IndexManager
    participant RF as RecordFile
    participant DB as Database

    QE->>QE: разобрать литералы по типам столбцов
    QE->>T: findById(значение первичного ключа)
    alt ключ уже существует
        QE-->>QE: DuplicateKeyException (запрос отменён целиком)
    end
    QE->>DB: referencedValueExists(родительская таблица, ключ)
    alt записи, на которую ссылается внешний ключ, нет
        QE-->>QE: ReferentialIntegrityException
    end
    loop для каждой вставляемой записи
        QE->>T: insert(row)
        T->>RF: appendInsert(row)
        Note over RF: длина + CRC32 + данные,<br/>запись в буфер
        T->>IM: onInsert(row)
        IM->>IM: обновить все индексы таблицы
    end
    QE->>DB: flush()
    DB->>RF: force() (out.flush + channel.force)
    QE-->>QE: QueryResult «добавлено записей — N»
```

Диаграмма запуска иллюстрирует зону Корочкина (`RecordFile`, `IndexManager`,
`CatalogStore`) и её стыковку с `Database`/`Table` (Полунин); диаграмма
`SELECT` — зону Полунина (`Parser`, `Predicates`, `Planner`) и стыковку с
индексом (Корочкин); диаграмма `INSERT` затрагивает обе зоны и является
основным сценарием совместной интеграции.

### 2.4. Форматы файлов на диске

Каталог данных после работы:

```
data/
??? catalog.db               каталог: схемы таблиц и описания индексов
??? cars.dat                 журнал изменений таблицы cars
??? sales.dat                журнал изменений таблицы sales
??? index/
    ??? cars__pk.idx         индекс первичного ключа
    ??? idx_cars_brand.idx   пользовательский индекс
    ??? sales__car_id__fk.idx индекс внешнего ключа
```

**Файл каталога и файл индекса** — «кадрированные» файлы: сигнатура, версия
формата, длина тела, CRC32 тела, тело. Чтение проверяет сигнатуру, версию и
контрольную сумму, после чего файл либо целиком принимается, либо считается
повреждённым (тогда индекс пересобирается по данным таблицы).

**Журнал таблицы `data/<таблица>.dat`** (append-only):

```
заголовок:  magic:"MNDB" | версия | имя таблицы
блок 1:     длина (4 Б) | CRC32 (4 Б) | операция (1 Б) + данные
блок 2:     ...
```

Операции: `1` — INSERT (значения всех столбцов), `2` — UPDATE (прежний ключ +
новая версия записи), `3` — DELETE (первичный ключ). Значения кодируются
двоично по типу столбца (int32, double, строка «длина + UTF-8», дата как число
дней от 1970-01-01, логическое — 1 байт).

Восстановление: файл читается последовательно; первый блок с неверной длиной,
несовпавшей CRC32 или неполными данными считается началом повреждённого хвоста
— он отбрасывается (файл обрезается до последнего целого блока), а о потере
байт сообщается в протоколе запуска. Дописывание новых изменений идёт после
обрезанного хвоста, поэтому база продолжает работать.

Компактификация (`\compact`, `\save`, корректное закрытие): актуальные записи
переписываются в новый файл (по одному блоку INSERT на запись), затем файл
атомарно подменяет журнал — объём файла возвращается к размеру данных.

### 2.5. Использованные паттерны проектирования

| Паттерн | Где применён | Ответственный |
|---|---|---|
| **DAO / Repository** | `RecordRepository` (`Table`), `SchemaRepository` (`Database`), `IndexRepository` (`IndexManager`) — доступ к данным скрыт за интерфейсами | Корочкин (интерфейсы), Полунин (реализации в `core`) |
| **Iterator** | `Table implements Iterable<Row>`, `Index implements Iterable<Integer>`, собственный итератор `IndexScanPlan.open()` с отложенным чтением записей | совместно |
| **Strategy** | `ScanPlan` (`FullScanPlan` / `IndexScanPlan`) — планировщик выбирает способ доступа; `Index` (`HashIndex` / `TreeIndex`) — способ организации индекса | `ScanPlan` — Полунин, `Index` — Корочкин |
| **Factory** | `IndexFactory.create(IndexDef, ValueType)` создаёт нужную структуру индекса | Корочкин |
| **Interpreter** | синтаксическое дерево (`Statement` и подклассы) + исполнитель `QueryExecutor`, который его обходит | Полунин |
| **Builder / компоновщик** | `Predicates` собирает условие `Predicate` из дерева выражений, `LogicalPredicate` — компоновщик логических связок | Полунин |
| **Facade** | `Database` — единая точка входа для таблиц, каталога и индексов | Полунин |
| **Observer (упрощённый)** | `IndexManager.onInsert/onUpdate/onDelete` — таблица не знает, какие индексы по ней построены | Корочкин (`IndexManager`), Полунин (вызовы из `Table`) |
| **Null Object** | `LogicalPredicate.alwaysTrue()` для запросов без `WHERE` | Полунин |
| **Шаблонный метод** | `AbstractIndex` реализует сохранение/загрузку, а подклассы задают только структуру (`keyValues`, `bucketValues`, `clearStructure`) | Корочкин |
| **Фабричный метод / неизменяемые значения** | фабричные методы `Column.pk/required/reference`, `IndexDef.forPrimaryKey/forForeignKey`, неизменяемые `Row`, `Value`, `Schema` | Полунин (`Column`, `Row`, `Value`, `Schema`), Корочкин (`IndexDef`) |

### 2.6. Алгоритм индексирования

**Структуры данных.** Индекс — отображение «значение индексируемого столбца ?
множество первичных ключей записей»:

* `HashIndex` — на `HashMap<Value, LinkedHashSet<Integer>>`; поиск по равенству
  в среднем O(1), диапазоны не поддерживаются;
* `TreeIndex` — на `TreeMap<Value, LinkedHashSet<Integer>>`; поиск по равенству
  и диапазону O(log n + k), обход ключей упорядочен по возрастанию значения.

Столбец первичного ключа и столбцы внешних ключей индексируются автоматически
(имена `таблица__pk`, `таблица__столбец__fk`) — это даёт O(1) проверку
уникальности и ссылочной целостности вместо O(n) просмотра таблицы.
Пользовательский индекс создаётся командой
`CREATE INDEX имя ON таблица (столбец) [USING HASH | TREE]` (по умолчанию
TREE, так как дерево обслуживает и равенство, и диапазоны).

**Сопровождение.** Каждое изменение данных проходит через `Table`, которая
передаёт запись в `IndexManager`; тот обновляет все индексы таблицы.
При изменении записи индекс не трогается, если ни значение индексируемого
столбца, ни первичный ключ не изменились.

**Оптимизация выборки.** Планировщик `Planner.plan()`:

1. из условия `WHERE` извлекаются простые сравнения вида «столбец *оператор*
   литерал», соединённые логическим `AND` (условия под `OR` и `NOT` индексом
   не обслуживаются);
2. для каждого сравнения ищется индекс по столбцу;
3. проверяется поддержка оператора: `=` — любой индекс, `<`, `<=`, `>`, `>=` —
   только `TreeIndex`, `<>` — индекс не применяется;
4. если подходящий индекс найден, выполняется доступ по индексу
   (`IndexScanPlan`), иначе — полный просмотр таблицы (`FullScanPlan`).

Проверка условия выполняется и после доступа по индексу, поэтому результат
доступа по индексу всегда совпадает с результатом полного просмотра
(это проверяется самотестом «результаты доступа по индексу совпадают с полным
просмотром»).

**Сохранение и восстановление.** Файл индекса записывается атомарно и содержит
имя, таблицу, столбец, тип структуры, число значений и сами пары
«значение ? ключи». При запуске индекс читается из файла и проверяется:
число ссылок должно совпадать с числом записей таблицы, а каждая ссылка —
указывать на существующую запись с тем же значением столбца. Если файла нет,
он повреждён или данные разошлись, индекс пересобирается по таблице, и об этом
сообщается в протоколе запуска.

*Разделение работы по алгоритму:* структуры `HashIndex`/`TreeIndex`, сопровождение,
сохранение и проверка согласованности — Корочкин; извлечение условий из `WHERE`
и выбор плана (шаги 1–2 и 4 планировщика) — Полунин; проверка поддержки
операторов (шаг 3) и контракт `Index.lookup/range` — совместно.

---

## 3. Тестирование

### 3.1. Самотесты (`run-tests.bat`, класс `minidb.selftest.SelfTests`)

15 сценариев, каждый работает в отдельном каталоге данных; проверка считается
проваленной, если получено неожидаемое значение или не возникло ожидаемое
исключение. Полный прогон занимает около 5 секунд. Каркас самотестов
(`SelfTests`, работа с временными каталогами, подсчёт итогов) написал
Корочкин; сценарии для своих модулей добавляли авторы этих модулей
(столбец «Автор»).

| № | Проверка | Что проверяется | Автор |
|---|---|---|---|
| 1 | инициализация схемы при первом запуске | создаются `cars`, `sales`, служебные индексы | Полунин |
| 2 | разбор запросов INSERT/SELECT/UPDATE/DELETE/CREATE/DROP | все виды запросов, `INSERT` с частью столбцов, многострочный `VALUES`, `COUNT(*)`, `LIMIT` | Полунин |
| 3 | уникальность первичного ключа | отказ при дублировании, в том числе внутри одного `INSERT` (запрос отменяется целиком) | Полунин |
| 4 | проверка типов и обязательных столбцов | отказ при несовместимом литерале, обязательный столбец, разбор даты в двух форматах | Полунин |
| 5 | ссылочная целостность между `cars` и `sales` | запрет вставки «висячего» внешнего ключа, удаления и изменения ссылаемой записи, удаления ссылаемой таблицы | Полунин |
| 6 | условия WHERE | `=`, `<>`, `<`, `<=`, `>`, `>=`, `AND`, `OR`, `NOT`, скобки, сравнение дат, логический столбец, имя таблицы перед столбцом | Полунин |
| 7 | выбор индекса планировщиком | индекс используется только по своему столбцу и своему оператору, хеш-индекс не обслуживает диапазоны, `EXPLAIN` показывает план | совместно |
| 8 | доступ по индексу против полного просмотра | для 9 разных условий результаты обоих способов доступа совпадают (дифференциальная проверка) | совместно |
| 9 | сохранение и загрузка индексов | после перезапуска индекс загружается из файла и используется в запросе | Корочкин |
| 10 | пересборка повреждённого индекса | испорченный файл индекса обнаруживается, индекс пересобирается по данным | Корочкин |
| 11 | восстановление после обрыва журнала | файл данных обрезан посреди записи и дополнен мусором: база загружает только целые записи, сообщает о потере байт и продолжает работать | Корочкин |
| 12 | сохранение данных на диск и обратное чтение | совпадение всех типов значений (включая строку с кириллицей) после перезапуска | Корочкин |
| 13 | DDL | `CREATE TABLE`/`DROP TABLE`, `IF [NOT] EXISTS`, запрет удаления служебного индекса, синтаксические ошибки | Полунин |
| 14 | жизненный цикл пользовательского индекса | обновление индекса при вставке, изменении и удалении, запрет дублирования имени, `DROP INDEX` | Корочкин |
| 15 | компактификация журнала | после `\save` файл уменьшается, а все данные и изменения сохраняются после перезапуска | Корочкин |

Результат прогона:

```text
[OK]   инициализация схемы при первом запуске
[OK]   разбор запросов INSERT/SELECT/UPDATE/DELETE/CREATE/DROP
[OK]   уникальность первичного ключа, в том числе внутри одного INSERT
[OK]   проверка типов и обязательных столбцов
[OK]   ссылочная целостность между cars и sales
[OK]   условия WHERE: сравнения, AND, OR, NOT, скобки, даты
[OK]   индекс используется только при подходящем условии
[OK]   результаты доступа по индексу совпадают с полным просмотром
[OK]   сохранение и загрузка индексов при перезапуске
[OK]   пересборка индекса при повреждённом файле
[OK]   восстановление после обрыва журнала таблицы
[OK]   сохранение данных на диск и обратное чтение
[OK]   DDL: CREATE TABLE, DROP TABLE, CREATE INDEX IF NOT EXISTS
[OK]   жизненный цикл пользовательского индекса
[OK]   компактификация журнала сохраняет данные

Всего проверок: 15, успешно: 15, ошибок: 0
```

### 3.2. Проверка восстановления после аварийного завершения

Сценарий из самотеста № 11 (автор — Корочкин) воспроизводит аварию детерминированно:

1. создаётся база, в неё вставляются 4 записи, база корректно закрывается
   (журнал компактифицируется — на диске 4 целых блока);
2. имитируется авария: файл `data/cars.dat` обрезается на 20 байт
   (последний блок становится неполным) и в конец дописываются 5 нулевых байт;
3. база открывается снова.

Результат: загружены 3 целые записи, четвёртая (оборванная) не восстанавливается,
в протоколе запуска появляется строка «журнал был оборван (потеряно N из M байт),
восстановлено 3 записей», файл обрезается до последнего целого блока, после чего
СУБД работает в обычном режиме. Аналогично ведёт себя индекс: повреждённый файл
`idx_cars_brand.idx` (самотест № 10) распознаётся по контрольной сумме и
пересобирается по данным таблицы.

### 3.3. Результаты тестирования производительности (`run-bench.bat`)

Генератор замеров `minidb.bench.PerformanceBenchmark` написан и запущен
Корочкиным; набор запросов и условий для выборки согласован с Полуниным.

**Методика.** Замеры выполнены генератором `minidb.bench.PerformanceBenchmark`:

* таблица `cars`, **100 000 записей**: 50 различных значений `brand` (по 2000
  записей), 5 значений `model`, уникальные значения `price` (1.0 … 100 000.0),
  дата и логический признак;
* заполнение — пакетами по 500 строк в одном `INSERT`, со сбросом данных на
  диск после каждого запроса (как в реальной работе);
* каждая серия — 100 одинаковых запросов, три прогревочных серии до начала
  измерений, условия выбираются генератором случайных чисел с фиксированным
  зерном (одинаковые условия для обоих вариантов — с индексом и без);
* окружение: Java 21.0.8, Windows 10 amd64, 12 процессоров, предел памяти JVM
  1500 МБ.

**Заполнение базы и обслуживание файлов**

| Операция | Время |
|---|---|
| вставка 100 000 записей пакетами по 500 строк (с `fsync`) | 6306 мс (15 858 записей/с) |
| построение индекса `idx_cars_brand` (brand) | 22 мс |
| построение индекса `idx_cars_price` (price, TREE) | 61 мс |
| открытие существующей базы (каталог, журналы, загрузка и проверка индексов) | 119 мс |
| контрольная точка (компактификация журналов + сохранение индексов) | 73 мс |
| размеры файлов | `cars.dat` 8513 КБ, `idx_cars_brand.idx` 391 КБ, `idx_cars_price.idx` 868 КБ |

**Выборка по равенству** (`WHERE brand = ?` — 2 % записей таблицы)

| Запрос | Без индекса, мс | С индексом, мс | Отношение |
|---|---:|---:|---:|
| `SELECT COUNT(*) ... WHERE brand = ?` | 1.203 | 0.120 | **10? быстрее** |
| `SELECT id, brand, price ... WHERE brand = ?` (?2000 строк в ответе) | 1.538 | 0.288 | **5? быстрее** |

Для сравнения: выборка по первичному ключу `WHERE id = ?` (служебный
хеш-индекс `cars__pk`) — **0.003 мс** на запрос, полный просмотр таблицы без
условия `SELECT COUNT(*) FROM cars` — **0.558 мс** на запрос.

**Диапазонный отбор `WHERE price > ?`: зависимость от селективности**

| Доля отобранных записей | Без индекса, мс | С индексом (TREE), мс | Отношение |
|---|---:|---:|---:|
| 90 % (`price > 10000.0`) | 0.952 | 10.340 | 10.9? медленнее |
| 50 % (`price > 50000.0`) | 0.928 | 4.912 | 5.3? медленнее |
| 10 % (`price > 90000.0`) | 0.854 | 0.483 | **2? быстрее** |
| 1 % (`price > 99000.0`) | 0.930 | 0.043 | **21? быстрее** |
| 0,1 % (`price > 99900.0`) | 0.854 | 0.007 | **128? быстрее** |

Здесь видна важная закономерность: доступ по индексу выигрывает тем сильнее,
чем выше селективность условия (чем меньше доля отобранных записей). Когда
условие отбирает большую часть таблицы, индекс проигрывает полному просмотру:
записи читаются по первичным ключам «вразброс», а сам полный просмотр идёт
последовательно по порядку записей. Текущий планировщик этот случай не
распознаёт — индекс выбирается всегда, если он подходит по столбцу и оператору
(направление развития: оценка стоимости на основе статистики и порог
селективности; задача на стыке зон — Полунин реализует оценку в `Planner`,
Корочкин поставляет статистику из индексов).

**Надёжность и её цена: сброс журнала на диск**

| Режим | Время изменения одной записи по ключу |
|---|---:|
| со сбросом на диск после каждого запроса (по умолчанию) | **20.8 мс** |
| без сброса (`\sync off`) | **0.0 мс** |

Гарантия сохранности данных при аварии стоит около 21 мс на каждый изменяющий
запрос: именно столько занимает `fsync` (запись журнала на устройство хранения).
Поэтому замеры изменения данных ниже выполнены с отключённым сбросом — иначе
фиксированные 21 мс полностью маскируют разницу в способе доступа.

**Изменение данных: `DELETE` и `UPDATE` по диапазону `price`**

Диапазоны значений не пересекаются, условия «с индексом» и «без индекса»
чередуются, каждый замер усредняется по двум прогонам.

| Изменяемых записей | Операция | Без индекса, мс | С индексом, мс | Отношение |
|---:|---|---:|---:|---:|
| 100 | `DELETE ... WHERE price > ? AND price <= ?` | 4.34 | 1.73 | **3? быстрее** |
| 100 | `UPDATE cars SET available = ... WHERE ...` | 2.48 | 1.46 | **2? быстрее** |
| 1000 | `DELETE ... WHERE price > ? AND price <= ?` | 5.67 | 3.59 | **2? быстрее** |
| 1000 | `UPDATE cars SET available = ... WHERE ...` | 3.90 | 2.32 | **2? быстрее** |
| 10000 | `DELETE ... WHERE price > ? AND price <= ?` | 17.56 | 17.41 | 1? (одинаково) |
| 10000 | `UPDATE cars SET available = ... WHERE ...` | 9.91 | 13.49 | 1.4? медленнее |

Вывод: индекс ускоряет **поиск** изменяемых записей (см. таблицу
селективности), но само изменение требует дописывания журнала и сопровождения
индексов для каждой записи, поэтому при большом числе изменяемых записей общее
время определяется их количеством, а не способом поиска; наличие индекса
добавляет расходы на его сопровождение.

**Проверка использования индекса (фрагмент вывода `EXPLAIN`)**

```text
EXPLAIN SELECT
  таблица: cars, записей: 55600
  условие: price > 50000.0
  способ доступа: доступ по индексу idx_cars_price (cars.price > 50000.0): отобрано ключей — 24900
  индекс: idx_cars_price, тип: TREE, значений: 55600, ссылок: 55600
  условия, проверенные на возможность индексации:
    price > 50000.0 — используется индекс idx_cars_price
EXPLAIN SELECT
  таблица: cars, записей: 55600
  условие: model = 'Lux'
  способ доступа: полный просмотр таблицы cars (55600 записей)
  условия, проверенные на возможность индексации:
    model = 'Lux' — индекса по столбцу нет
```

### 3.4. Итоги тестирования

| Что проверялось | Результат |
|---|---|
| Корректность (15 сценариев, включая дифференциальную проверку «индекс против сканирования») | все пройдены |
| Ограничения целостности (ключ, внешний ключ, типы, обязательные столбцы, атомарность запроса) | ошибки фиксируются до применения изменений |
| Восстановление после сбоя (обрыв журнала, повреждение индекса, повреждение каталога) | восстанавливается корректная часть данных, индекс пересобирается |
| Производительность выборки | ускорение от 5? до 128? на селективных условиях; замедление до 10.9? на неселективных (ограничение планировщика) |
| Производительность изменения данных | 2–3? на селективных условиях; при массовом изменении выигрыша нет |
| Цена надёжности | ?21 мс на изменяющий запрос (сброс журнала на диск), отключается командой `\sync off` |

---

## 4. Инструкция пользователя

Раздел написан Полуниным (оболочка, язык запросов, ограничения) совместно с
Корочкиным (требования, сборка и запуск, служебные команды хранилища).

### 4.1. Требования и установка

* JDK 8 или новее (`javac` и `java`). Проект собирается и проверен на JDK 21,
  исходный код совместим с Java 8 (`-source 8 -target 8`).
* Сценарии `*.bat` рассчитаны на Windows; на других системах используются
  команды `javac`/`java` напрямую (см. раздел «Быстрый старт»).

Если JDK нет в `PATH`, сценарии ищут его в стандартных каталогах
(`%ProgramFiles%\Java`, `Eclipse Adoptium`, `Corretto`, `%USERPROFILE%\.jdks`,
среда JetBrains Runtime и др.) или берут значение переменной `JAVA_HOME`:

```bat
set JAVA_HOME=C:\Program Files\Java\jdk-21
```

### 4.2. Сборка и запуск

```bat
compile.bat                 :: собрать проект в build\classes
run.bat                     :: запустить оболочку, данные в каталоге .\data
run.bat -d D:\bases\shop    :: своя база данных
run.bat -s demo.sql         :: выполнить сценарий и выйти
run.bat -x "SELECT * FROM cars;"    :: выполнить запрос и выйти
run.bat -e                  :: печатать выполняемые запросы
run-tests.bat               :: самотесты
run-bench.bat               :: замеры производительности
run-bench.bat 20000 50      :: 20 000 записей, 50 запросов в серии
```

Прямой запуск без сценариев (любая ОС):

```bash
javac -encoding UTF-8 -d build/classes $(find src -name '*.java')
java -Dfile.encoding=UTF-8 -cp build/classes minidb.Main -d ./data
```

### 4.3. Работа в оболочке

Запросы завершаются точкой с запятой (можно набирать в несколько строк),
регистр ключевых слов и имён не важен. Служебные команды:

| Команда | Действие |
|---|---|
| `\h`, `help` | справка |
| `\dt`, `tables` | список таблиц с числом записей и индексов |
| `\d <таблица>` | описание таблицы: столбцы, типы, индексы |
| `\di`, `indexes` | список индексов (тип, назначение, число значений) |
| `\i <файл>`, `source <файл>` | выполнить сценарий из файла |
| `\save` | сохранить данные, индексы и каталог на диск (контрольная точка) |
| `\compact` | компактифицировать журналы таблиц |
| `\reindex` | пересобрать все индексы |
| `\timing` | включить/выключить вывод времени выполнения |
| `\sync on\|off` | включить/выключить сброс журнала на диск после каждого запроса |
| `\q`, `exit` | выход (данные сохраняются) |

Пример сеанса:

```text
minidb> SELECT * FROM cars;
+----+--------+---------+---------+------------+-----------+
| id | brand  | model   | price   | produced   | available |
+----+--------+---------+---------+------------+-----------+
|  1 | Toyota | Camry   | 25000.0 | 2023-04-12 | TRUE      |
|  2 | BMW    | 320i    | 41000.0 | 2024-02-01 | TRUE      |
|  3 | Lada   | Vesta   | 12000.0 | 2022-09-30 | FALSE     |
+----+--------+---------+---------+------------+-----------+
(3 строк, 0.05 мс, просмотрено записей: 3) [план: полный просмотр таблицы cars (3 записей)]

minidb> CREATE INDEX idx_cars_brand ON cars (brand);
CREATE INDEX: индекс idx_cars_brand построен по столбцу cars.brand (TREE), значений — 3, записей — 3

minidb> EXPLAIN SELECT * FROM cars WHERE brand = 'Toyota';
EXPLAIN SELECT
  таблица: cars, записей: 3
  условие: brand = 'Toyota'
  способ доступа: доступ по индексу idx_cars_brand (cars.brand = 'Toyota'): отобрано ключей — 1
  индекс: idx_cars_brand, тип: TREE, значений: 3, ссылок: 3
```

### 4.4. Поддерживаемый язык запросов

```ebnf
запрос      ::= createTable | dropTable | createIndex | dropIndex
              | insert | select | update | delete | explain
createTable ::= "CREATE TABLE" ["IF NOT EXISTS"] имя "(" столбец {"," столбец} ")"
столбец     ::= имя тип ["PRIMARY KEY" | "NOT NULL" | "REFERENCES" таблица "(" столбец ")"]
тип         ::= INT | DOUBLE | VARCHAR[(n)] | DATE | BOOLEAN
dropTable   ::= "DROP TABLE" ["IF EXISTS"] имя
createIndex ::= "CREATE INDEX" ["IF NOT EXISTS"] имя "ON" таблица "(" столбец ")"
                ["USING" ("HASH" | "TREE")]
dropIndex   ::= "DROP INDEX" ["IF EXISTS"] имя
insert      ::= "INSERT INTO" таблица ["(" столбец {"," столбец} ")"] "VALUES" кортеж {"," кортеж}
кортеж      ::= "(" литерал {"," литерал} ")"
select      ::= "SELECT" ("*" | столбец {"," столбец} | "COUNT(*)") "FROM" таблица
                ["WHERE" условие] ["LIMIT" число]
update      ::= "UPDATE" таблица "SET" имя "=" литерал {"," имя "=" литерал} ["WHERE" условие]
delete      ::= "DELETE FROM" таблица ["WHERE" условие]
explain     ::= "EXPLAIN" запрос
условие     ::= или | условие "AND" условие | "NOT" условие | "(" условие ")"
или         ::= сравнение {"OR" сравнение}
сравнение   ::= (столбец | литерал) ("=" | "<>" | "<" | "<=" | ">" | ">=") (литерал | столбец)
литерал     ::= число | "строка в апострофах" | "TRUE" | "FALSE"
```

Примеры (все проверены самотестами и сценарием `demo.sql`):

```sql
INSERT INTO cars VALUES (1, 'Toyota', 'Camry', 25000.0, '2023-04-12', TRUE);
INSERT INTO cars (id, brand) VALUES (2, 'BMW');
INSERT INTO cars VALUES (7, 'Kia', 'Rio', 18500.0, '2024-02-02', TRUE),
                        (8, 'Ford', 'Focus', 21000.0, '2023-07-19', FALSE);
SELECT * FROM cars;
SELECT brand, price FROM cars WHERE price > 20000.0;
SELECT COUNT(*) FROM cars WHERE brand = 'Kia' AND available = TRUE;
SELECT * FROM cars WHERE produced > '2023-01-01' LIMIT 10;
UPDATE cars SET price = 30000.0 WHERE id = 2;
UPDATE cars SET price = 19500.0, available = FALSE WHERE brand = 'Lada';
DELETE FROM cars WHERE brand = 'Toyota';
CREATE INDEX idx_cars_brand ON cars (brand);
CREATE INDEX idx_cars_price ON cars (price) USING TREE;
EXPLAIN SELECT * FROM cars WHERE price > 40000.0;
CREATE TABLE parts (id INT PRIMARY KEY, name VARCHAR(40) NOT NULL, weight DOUBLE);
DROP TABLE IF EXISTS parts;
```

Частые ошибки и сообщения СУБД:

| Ситуация | Сообщение |
|---|---|
| дублирование ключа | `нарушена уникальность первичного ключа: в таблице cars уже есть запись с id = 1` |
| «висячий» внешний ключ | `нарушен внешний ключ: sales.car_id = 999 — в таблице cars нет записи с таким значением id` |
| удаление ссылаемой записи | `нельзя удалить запись cars с id = 4: на неё ссылается таблица sales (например, id = 2)` |
| несовпадение типа | `значение 'недорого' не может быть приведено к типу DOUBLE: ожидается число, например 25000.0` |
| пропущен обязательный столбец | `для обязательного столбца cars.brand не задано значение` |
| синтаксис | `ожидается ключевое слово FROM, получено: 'cars' (позиция 9 в запросе: SELECT * cars)` |

### 4.5. Ограничения текущей реализации

* одна таблица в запросе — соединения (`JOIN`) не поддерживаются; связь между
  таблицами обеспечивается внешним ключом и проверками ссылочной целостности;
* нет `ORDER BY`, `GROUP BY`, агрегатов кроме `COUNT(*)`, подзапросов,
  `ALTER TABLE`, представлений и триггеров;
* отсутствует значение `NULL`: незаданные необязательные столбцы получают
  значения по умолчанию (0, 0.0, пустая строка, 1970-01-01, FALSE);
* первичный ключ — ровно один столбец типа `INT`;
* в `VALUES` и `SET` допускаются только литералы (без арифметики и функций);
* транзакций нет: гарантируется атомарность отдельного запроса (проверки
  выполняются до применения изменений);
* одновременный доступ нескольких процессов к одному каталогу данных не
  поддерживается (файлы удерживаются открытыми; на Windows подмена файлов при
  компактификации возможна только при закрытой базе в другом процессе);
* планировщик выбирает индекс без оценки стоимости (см. раздел 3.3);
* интерактивный ввод рассчитан на консоль: для выполнения набора запросов из
  файла используйте `run.bat -s файл.sql` (или команду `\i файл.sql` внутри
  оболочки) — перенаправление ввода `run.bat < файл` в Windows ненадёжно,
  так как запускающий сценарий обращается к `javac` до старта программы.

---

## 5. Распределение работы

Работа выполнена командой из двух человек. Проект разделён по пакетам так,
чтобы каждый участник отвечал за законченную часть системы с понятными
границами, а общие места (стык таблиц с хранилищем и индексами, планировщик,
документация) делались совместно.

### 5.1. Состав и роли

| Участник | Роль | Пакеты и файлы |
|---|---|---|
| **Полунин Алексей** | язык запросов и ядро | `minidb.query` (+ `ast`, `predicate`, `plan`), `minidb.type`, `minidb.core`, `minidb.exception`, `minidb.cli`, `minidb.Main`, `demo.sql` |
| **Корочкин Андрей** | хранение, индексы и тестирование | `minidb.storage`, `minidb.dao`, `minidb.index`, `minidb.selftest`, `minidb.bench`, все `.bat`-скрипты, `readme.md` |

### 5.2. Зоны индивидуальной ответственности

| Исполнитель | Направление | Что сделано |
|---|---|---|
| Полунин | Система типов | пять типов данных (`Value` и наследники), сравнение и приведение значений (`ValueType`), разбор литералов |
| Полунин | Модель данных | `Database` (фасад), `Table`, `Catalog`, `Schema`, `Column`, `Row`; создание и удаление таблиц, проверка ссылочной целостности (`childrenOf`, `referencedValueExists`) |
| Полунин | Лексер, парсер, AST | рекурсивный спуск, синтаксическое дерево `Statement` и подклассов, сообщения о синтаксических ошибках с позицией |
| Полунин | Условия отбора | `Predicate`, `FieldPredicate`, `LogicalPredicate`, `Predicates` (сборка условия из дерева выражений) |
| Полунин | Исполнитель запросов | `QueryExecutor`: `INSERT`/`SELECT`/`UPDATE`/`DELETE`, DDL, `EXPLAIN`, проверки уникальности ключа и внешних ключей, атомарность запроса |
| Полунин | Исключения | иерархия `DbException`, `ParseException`, `DuplicateKeyException`, `ReferentialIntegrityException` и др., тексты сообщений |
| Полунин | Интерфейс | `ConsoleShell`, `TablePrinter`, служебные команды, `Main` и параметры командной строки |
| Полунин | Сценарии и тесты ядра | `demo.sql`, самотесты № 1–6 и 13 (схема, разбор запросов, ключи, типы, целостность, `WHERE`, DDL) |
| Корочкин | Журнал и кодирование | `RecordFile` (append-only журнал с длиной и CRC32 блока), `ValueCodec` (двоичное кодирование значений) |
| Корочкин | Надёжность хранилища | `AtomicFiles`, `CatalogStore`, атомарная запись (временный файл + переименование), `fsync`, обрезка оборванного хвоста, компактификация |
| Корочкин | Индексы | `HashIndex`, `TreeIndex`, `AbstractIndex`, `IndexFactory`, диапазонный и точечный поиск |
| Корочкин | Сопровождение индексов | `IndexManager`: `onInsert/onUpdate/onDelete`, сохранение, загрузка, проверка согласованности (`validate`), пересборка |
| Корочкин | Интерфейсы доступа | пакет `dao`: `RecordRepository`, `SchemaRepository`, `IndexRepository` |
| Корочкин | Самотесты хранилища и индексов | каркас `SelfTests`, тесты № 9–12, 14, 15 (индексы, обрыв журнала, перекодирование типов, компактификация) |
| Корочкин | Замеры и сборка | `PerformanceBenchmark`, эксперимент по восстановлению после сбоя, `compile.bat`, `run.bat`, `run-tests.bat`, `run-bench.bat`, `find-java.bat` |
| Корочкин | Документация-сборка | ведение `readme.md`, диаграммы Mermaid, оформление списка источников |

### 5.3. Совместные задачи

Эти задачи выполнялись обоими участниками; у каждого своя часть работы
внутри задачи.

| Совместная задача | Полунин | Корочкин |
|---|---|---|
| Проектирование архитектуры и контрактов между модулями | интерфейсы `ScanPlan`, `Predicate`, `SchemaRepository`; формат `QueryResult` | интерфейсы `Index`, `RecordRepository`, `IndexRepository`; формат файлов |
| Интеграция `Table` ? `RecordFile` ? `IndexManager` | логика `Table.insert/update/delete`, порядок проверок и вызовов | `appendInsert/appendUpdate/appendDelete`, `onInsert/onUpdate/onDelete`, `flush/force`, загрузка при `Database.open()` |
| Планировщик `Planner` и `IndexScanPlan` | извлечение условий из `WHERE`, выбор плана, повторная проверка условия, `EXPLAIN` | `lookup/range` и поддержка операторов индексами, согласованность индекса с данными; тесты № 7 и 8 (индекс против полного просмотра) |
| Перекрёстное ревью и Javadoc | проверка кода `storage`, `index`; Javadoc своих пакетов | проверка кода `query`, `core`; Javadoc своих пакетов |
| Документация и защита | разделы 1.2, 4.3–4.5 `readme.md`, демонстрация оболочки и языка запросов | разделы 2.4, 2.6, 3, 4.1–4.2 `readme.md`, демонстрация восстановления и замеров |

### 5.4. Контракты на стыке зон

Изменения интерфейсов, пересекающих границу зон, согласуются обоими
участниками:

| Контракт | Поставщик | Потребитель |
|---|---|---|
| `RecordRepository` / `RecordFile` (добавление, изменение, удаление записи в журнале) | Корочкин | `Table` (Полунин) |
| `IndexManager.onInsert/onUpdate/onDelete` | Корочкин | `Table` (Полунин) |
| `IndexRepository.forColumn(...)`, `Index.lookup/range` | Корочкин | `Planner`, `IndexScanPlan` (Полунин) |
| `Catalog`, `Schema`, `IndexDef` и `CatalogStore.save/load` | Полунин (модель), Корочкин (запись на диск) | оба |
| `Value`, `ValueType`, `Row` | Полунин | `ValueCodec`, `Index` (Корочкин) |
| `Database.open()/flush()/checkpoint()/close()` | Полунин | `SelfTests`, `PerformanceBenchmark` (Корочкин) |

### 5.5. Баланс нагрузки

В таблицах 5.2–5.3 восемь направлений закреплено за каждым участником и пять
совместных задач выполняются обоими. Доля совместной работы у каждого —
5 из 13 пунктов, то есть около 38 %, что не превышает 50 %; остальная часть
(?62 %) — индивидуальная.

---

## 6. Выводы

1. Разработана упрощённая СУБД на Java: две таблицы, связанные внешним ключом,
   пять типов данных, файловое хранение с загрузкой при запуске, консольный
   интерфейс и SQL-подобный язык (вставка, выборка, изменение, удаление,
   создание и удаление таблиц, индексы, `EXPLAIN`).
2. Выбранная модель хранения (журнал изменений с длиной и CRC32 каждого блока,
   атомарная замена файлов, `fsync` после запроса) обеспечивает
   воспроизводимое восстановление: после искусственного обрыва файла СУБД
   загружает только целые записи, сообщает о потере байт и продолжает работу.
   Цена надёжности измерена: около 21 мс на изменяющий запрос.
3. Индексирование даёт многократный выигрыш на селективных условиях
   (5–128? на 100 000 записей) и полностью снимает затраты на проверку
   уникальности первичного ключа (0.003 мс против 0.558 мс на полный просмотр).
   Хеш-индекс и дерево поиска оказались достаточными структурами для условий
   равенства и диапазона.
4. Замеры показали и границы применимости индекса: при низкой селективности
   условия (десятки процентов таблицы) доступ по индексу проигрывает
   последовательному просмотру в 5–11 раз, а на массовых изменениях данных
   выигрыш исчезает, так как время определяется сопровождением журнала и
   индексов. Это указывает на главное направление развития — оценку стоимости
   плана на основе статистики.
5. Разделение на модули (типы, хранилище, индексы, язык запросов, интерфейс) и
   использование паттернов (Repository/DAO, Iterator, Strategy, Factory,
   Interpreter, Facade) позволили добавлять возможности независимо: например,
   новый способ организации индекса требует только реализации интерфейса
   `Index` и ветки в `IndexFactory`, не затрагивая планировщик и исполнитель.
6. Чёткие границы пакетов и согласованные интерфейсы (`RecordRepository`,
   `IndexRepository`, `ScanPlan`, `Index`) позволили двум участникам
   параллельно вести ядро с языком запросов (Полунин А.) и хранилище с
   индексами и тестами (Корочкин А.), а совместную работу ограничить
   стыками модулей: интеграцией `Table` с журналом и индексами и планировщиком.

---

## 7. Список использованных источников

1. Документация Java SE 8 API Specification [Электронный ресурс]. — URL:
   https://docs.oracle.com/javase/8/docs/api/ (дата обращения: 15.11.2026).
2. The Java Tutorials: File I/O (NIO.2), `java.nio.channels.FileChannel`,
   `java.nio.file.Files` [Электронный ресурс]. — URL:
   https://docs.oracle.com/javase/tutorial/essential/io/ (дата обращения: 15.11.2026).
3. Кнут Д. Искусство программирования. Том 3. Сортировка и поиск. — М.:
   Вильямс, 2019. — 832 с.
4. Кормен Т., Лейзерсон Ч., Ривест Р., Штайн К. Алгоритмы: построение и
   анализ. — М.: Вильямс, 2013. — 1328 с.
5. Дейт К. Введение в системы баз данных. — М.: Вильямс, 2019. — 1328 с.
6. Документация SQLite: формат файла базы данных, журнал предварительной
   записи (WAL), прагма `synchronous` [Электронный ресурс]. — URL:
   https://www.sqlite.org/fileformat.html, https://www.sqlite.org/pragma.html
   (дата обращения: 15.11.2026).
7. Рефакторинг.Гуру: паттерны проектирования (Repository, Strategy, Factory,
   Iterator, Facade, Template Method) [Электронный ресурс]. — URL:
   https://refactoring.guru/ru/design-patterns (дата обращения: 15.11.2026).
8. MySQL 8.0 Reference Manual: оптимизация запросов, использование индексов
   B-tree и hash-индексов, `EXPLAIN` [Электронный ресурс]. — URL:
   https://dev.mysql.com/doc/refman/8.0/en/optimization.html (дата обращения: 15.11.2026).
9. PostgreSQL 16 Documentation: Indexes, `EXPLAIN`, Vacuum и компактификация
   [Электронный ресурс]. — URL: https://www.postgresql.org/docs/16/indexes.html
   (дата обращения: 15.11.2026).
10. Бейли Л., Морозов Е. Java: руководство для начинающих. — М.: Диалектика,
    2020. — 704 с.
11. Gamma E., Helm R., Johnson R., Vlissides J. Design Patterns: Elements of
    Reusable Object-Oriented Software. — Addison-Wesley, 1994. — 395 p.
12. Официальная документация Oracle по утилите `javac` и файлам-аргументам
    (`@argfile`) [Электронный ресурс]. — URL:
    https://docs.oracle.com/javase/8/docs/technotes/tools/windows/javac.html
    (дата обращения: 15.11.2026).