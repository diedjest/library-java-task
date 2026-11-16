package ru.vsu.cs.uvarovdp.repository;

import ru.vsu.cs.uvarovdp.entity.AbstractEntity;

import java.util.List;
import java.util.Optional;

public interface AbstractRepository<E extends AbstractEntity<ID>, ID> {

    void save(E entity);

    boolean delete(E entity);

    boolean deleteById(ID id);

    Optional<E> findById(ID id);

    List<E> findAll();
}
