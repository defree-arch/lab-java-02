package minidb;

import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.io.UnsupportedEncodingException;
import java.nio.charset.Charset;
import java.nio.file.Paths;

import minidb.cli.ConsoleShell;
import minidb.core.Database;
import minidb.exception.DbException;
import minidb.query.SqlScript;

public final class Main {

    private Main() {
    }

    public static void main(String[] args) {
        String dataDirectory = ".";
        String script = null;
        String exec = null;
        boolean echo = false;
        for (int i = 0; i < args.length; i++) {
            String argument = args[i];
            if (("-d".equals(argument) || "--data".equals(argument)) && i + 1 < args.length) {
                dataDirectory = args[++i];
            } else if (("-s".equals(argument) || "--script".equals(argument)) && i + 1 < args.length) {
                script = args[++i];
                echo = true;
            } else if (("-x".equals(argument) || "--exec".equals(argument)) && i + 1 < args.length) {
                exec = args[++i];
            } else if ("-e".equals(argument) || "--echo".equals(argument)) {
                echo = true;
            } else if ("-h".equals(argument) || "--help".equals(argument)) {
                printUsage();
                return;
            } else {
                System.err.println("Неизвестный параметр: " + argument);
                printUsage();
                System.exit(2);
                return;
            }
        }
        PrintStream out = utf8Output();
        Database database = new Database(Paths.get(dataDirectory).toAbsolutePath());
        try {
            database.open();
        } catch (DbException e) {
            System.err.println("Не удалось открыть базу данных: " + e.getMessage());
            System.exit(1);
            return;
        }
        ConsoleShell shell = new ConsoleShell(database, System.in, out, echo, Charset.forName("UTF-8"));
        boolean success = true;
        try {
            if (exec != null) {
                for (String sql : SqlScript.split(exec)) {
                    success &= shell.executeStatement(sql);
                }
            } else if (script != null) {
                shell.printBanner();
                shell.runScript(Paths.get(script));
            } else {
                shell.printBanner();
                shell.runInteractive();
            }
        } finally {
            try {
                database.close();
            } catch (DbException e) {
                System.err.println("Ошибка при сохранении данных: " + e.getMessage());
                success = false;
            }
        }
        if (!success) {
            System.exit(1);
        }
    }

    private static PrintStream utf8Output() {
        try {
            return new PrintStream(new FileOutputStream(FileDescriptor.out), true, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            return System.out;
        }
    }

    private static void printUsage() {
        System.out.println("Мини-СУБД, лабораторная работа №2");
        System.out.println("Использование: java minidb.Main [параметры]");
        System.out.println("  -d, --data DIR     каталог базы данных (по умолчанию текущий каталог)");
        System.out.println("  -s, --script FILE  выполнить сценарий из файла и завершить работу");
        System.out.println("  -x, --exec SQL     выполнить запрос(ы) и завершить работу");
        System.out.println("  -e, --echo         печатать выполняемые запросы");
        System.out.println("  -h, --help         эта справка");
    }
}
