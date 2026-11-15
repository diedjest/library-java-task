package ru.vsu.cs.uvarovdp.ex;

public class ConcurrentUpdateException extends AppException {
    public ConcurrentUpdateException() {
        super("Книга изменена или удалена другим пользователем. Обновите данные и повторите операцию");
    }
}
