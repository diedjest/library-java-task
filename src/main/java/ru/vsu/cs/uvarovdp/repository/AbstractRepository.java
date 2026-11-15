package ru.vsu.cs.uvarovdp.repository;

import ru.vsu.cs.uvarovdp.entity.AbstractEntity;

import java.util.List;
import java.util.Optional;

public interface AbstractRepository<E extends AbstractEntity<ID>, ID> {

    void save(E entity);

    /** Returns true if the entity existed and was deleted. */
    boolean delete(E entity);

    /** Returns false for a missing or null identifier. */
    boolean deleteById(ID id);

    Optional<E> findById(ID id);

    List<E> findAll();
}
