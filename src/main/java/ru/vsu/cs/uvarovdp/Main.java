package ru.vsu.cs.uvarovdp;

import ru.vsu.cs.uvarovdp.config.ConfigReader;
import ru.vsu.cs.uvarovdp.db.DataSourceFactory;
import ru.vsu.cs.uvarovdp.db.DatabaseMigrator;
import ru.vsu.cs.uvarovdp.ex.RepositoryException;
import ru.vsu.cs.uvarovdp.factory.ConsoleUIFactory;
import ru.vsu.cs.uvarovdp.factory.LibraryServiceFactory;
import ru.vsu.cs.uvarovdp.service.LibraryService;
import ru.vsu.cs.uvarovdp.ui.ConsoleUI;

import javax.sql.DataSource;

public class Main {

    public static void main(String[] args) {
        ConfigReader configReader = new ConfigReader(System.getenv());
        DataSource dataSource;
        try {
            dataSource = DataSourceFactory.create(configReader.readDatabaseConfig());
            DataSource migrationSource = DataSourceFactory.create(configReader.readMigrationConfig());
            new DatabaseMigrator(migrationSource, configReader.readChangelog()).migrate();
        } catch (RepositoryException | IllegalArgumentException e) {
            System.err.println(e.getMessage());
            System.exit(1);
            return;
        }

        LibraryService libraryService = LibraryServiceFactory.createJdbcService(dataSource);
        ConsoleUI ui = ConsoleUIFactory.create(libraryService);
        ui.start();
    }
}
