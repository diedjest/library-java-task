package ru.vsu.cs.uvarovdp.config;

import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import ru.vsu.cs.uvarovdp.repository.BookRepository;
import ru.vsu.cs.uvarovdp.repository.impl.JdbcBookRepository;
import ru.vsu.cs.uvarovdp.service.LibraryService;
import ru.vsu.cs.uvarovdp.service.impl.LibraryServiceImpl;
import ru.vsu.cs.uvarovdp.util.IsbnValidator;
import ru.vsu.cs.uvarovdp.util.impl.IsbnValidatorImpl;

import javax.sql.DataSource;

@Configuration(proxyBeanMethods = false)
class LibraryConfiguration {

    @Bean
    @DependsOnDatabaseInitialization
    BookRepository bookRepository(DataSource dataSource) {
        return new JdbcBookRepository(dataSource);
    }

    @Bean
    IsbnValidator isbnValidator() {
        return new IsbnValidatorImpl();
    }

    @Bean
    LibraryService libraryService(BookRepository repository, IsbnValidator isbnValidator) {
        return new LibraryServiceImpl(repository, isbnValidator);
    }
}
