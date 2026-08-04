package com.numi.modules.transaction.service;

import com.numi.common.enums.TransactionSource;
import com.numi.common.enums.TransactionType;
import com.numi.common.event.BudgetSpendingChangedEvent;
import com.numi.common.exception.BusinessRuleException;
import com.numi.common.exception.ConflictException;
import com.numi.common.exception.ResourceNotFoundException;
import com.numi.common.sync.SyncEntityType;
import com.numi.common.sync.TombstoneService;
import com.numi.modules.category.entity.Category;
import com.numi.modules.category.service.CategoryService;
import com.numi.modules.transaction.dto.CreateTransactionRequest;
import com.numi.modules.transaction.dto.UpdateTransactionRequest;
import com.numi.modules.transaction.entity.Transaction;
import com.numi.modules.transaction.repository.CategorySpending;
import com.numi.modules.transaction.repository.TransactionRepository;
import com.numi.modules.transaction.repository.TransactionTotals;
import com.numi.modules.user.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class TransactionServiceImpl implements TransactionService {

    private final TransactionRepository transactionRepository;
    private final CategoryService categoryService;
    private final UserService userService;
    private final ApplicationEventPublisher eventPublisher;
    private final TombstoneService tombstoneService;

    @Override
    public Page<Transaction> search(UUID userId, TransactionFilter filter, Pageable pageable) {
        validateRange(filter.from(), filter.to());
        validateAmountRange(filter);

        return transactionRepository.search(
                userId,
                filter.from(), filter.to(),
                filter.type(), filter.categoryId(),
                filter.minAmount(), filter.maxAmount(),
                filter.source(), toLikePattern(filter.search()),
                pageable);
    }

    /** Debe coincidir con el ESCAPE de la consulta en TransactionRepository. */
    private static final String LIKE_ESCAPE = "!";

    /**
     * Convierte el texto buscado en el patrón LIKE que espera el repositorio.
     * <p>
     * Escapa los comodines: el usuario escribe texto, no patrones SQL. Sin esto,
     * buscar "50%" traería cualquier descripción que contenga "50" (y con un
     * "%" suelto, absolutamente todas), y un "_" haría de comodín de un carácter.
     * <p>
     * Se usa '!' como carácter de escape en vez del '\' habitual para no
     * arrastrar el doble escapado de Java ni depender de standard_conforming_strings.
     * El propio '!' se escapa primero: si se hiciera al final, se escaparían
     * también los '!' que acaba de introducir el escapado de % y _.
     */
    private String toLikePattern(String search) {
        if (search == null) {
            return null;
        }
        String escaped = search.trim()
                .replace(LIKE_ESCAPE, LIKE_ESCAPE + LIKE_ESCAPE)
                .replace("%", LIKE_ESCAPE + "%")
                .replace("_", LIKE_ESCAPE + "_");

        // A minúsculas aquí y no en SQL: la consulta compara contra
        // lower(t.description), que es justo la expresión indexada por
        // idx_tx_description_trgm.
        return "%" + escaped.toLowerCase(Locale.ROOT) + "%";
    }

    @Override
    public Transaction get(UUID userId, UUID transactionId) {
        return transactionRepository.findByIdAndUserId(transactionId, userId)
                .orElseThrow(() -> ResourceNotFoundException.of("Movimiento", transactionId));
    }

    @Override
    @Transactional
    public Transaction create(UUID userId, CreateTransactionRequest request) {
        return create(userId, request, TransactionSource.MANUAL, null);
    }

    @Override
    @Transactional
    public Transaction create(UUID userId, CreateTransactionRequest request,
                              TransactionSource source, UUID sourceReferenceId) {

        Transaction alreadyThere = resolveClientId(userId, request.id());
        if (alreadyThere != null) {
            return alreadyThere;
        }

        // categoryService.get lanza 404 si la categoría es de otro usuario, así
        // que aquí ya no hace falta comprobar el dueño.
        Category category = categoryService.get(userId, request.categoryId());

        if (category.isArchived()) {
            // Al crear sí se prohíbe: archivar una categoría significa "ya no la
            // uso". Editar un movimiento viejo que la usa es otra cosa (ver update).
            throw new BusinessRuleException(
                    "La categoría '%s' está archivada. Restáurala o elige otra.".formatted(category.getName()));
        }

        Transaction transaction = Transaction.builder()
                .user(userService.getById(userId))
                .category(category)
                // El tipo se deriva: la categoría es la única fuente de verdad.
                // Aceptarlo del cliente permitiría pedir un ingreso en una
                // categoría de gasto, y la FK compuesta lo rechazaría con un 500
                // opaco en vez de con un error entendible.
                .type(category.getType())
                .amount(request.amount())
                .currency(userService.getPreferences(userId).getCurrency())
                .transactionDate(request.transactionDate())
                .description(request.description().trim())
                .notes(trimToNull(request.notes()))
                .source(source)
                .sourceReferenceId(sourceReferenceId)
                .build();

        // Fuera del builder: el id vive en BaseEntity y @Builder de Lombok solo
        // cubre los campos de la propia clase. Null significa "asígnalo tú",
        // que es lo que hace el @PrePersist de BaseEntity.
        transaction.setId(request.id());

        Transaction saved = transactionRepository.save(transaction);
        log.debug("Movimiento {} creado ({}) por el usuario {}", saved.getId(), source, userId);

        // Solo los gastos pueden cruzar un límite de presupuesto. El listener
        // evalúa el aviso AFTER_COMMIT, ya con este gasto contabilizado.
        if (category.getType() == TransactionType.EXPENSE) {
            eventPublisher.publishEvent(
                    new BudgetSpendingChangedEvent(userId, YearMonth.from(saved.getTransactionDate())));
        }
        return saved;
    }

    @Override
    @Transactional
    public Transaction update(UUID userId, UUID transactionId, UpdateTransactionRequest request) {
        Transaction transaction = get(userId, transactionId);
        Category target = categoryService.get(userId, request.categoryId());

        // Una categoría archivada se tolera si el movimiento YA la tenía: obligar
        // a recategorizar un gasto de hace seis meses solo para corregirle una
        // errata sería absurdo, y reescribiría el historial.
        //
        // Pero mover un movimiento HACIA una categoría archivada sí se rechaza:
        // eso es empezar a usarla otra vez.
        boolean movingToArchived = target.isArchived()
                && !target.getId().equals(transaction.getCategory().getId());

        if (movingToArchived) {
            throw new BusinessRuleException(
                    "La categoría '%s' está archivada. Restáurala o elige otra.".formatted(target.getName()));
        }

        transaction.setCategory(target);
        // El tipo sigue a la categoría: mover un movimiento de "Mercado" a
        // "Salario" lo convierte en ingreso, que es lo que el usuario pidió.
        transaction.setType(target.getType());
        transaction.setAmount(request.amount());
        transaction.setTransactionDate(request.transactionDate());
        transaction.setDescription(request.description().trim());
        transaction.setNotes(trimToNull(request.notes()));

        // currency y source no se tocan: updatable=false. La divisa es un
        // snapshot histórico y el origen es un hecho, no una opinión.
        return transaction;
    }

    @Override
    @Transactional
    public void delete(UUID userId, UUID transactionId) {
        // get primero: garantiza el 404 en vez de un borrado silencioso de cero
        // filas que devolvería 204 aunque el id fuera de otro usuario.
        Transaction transaction = get(userId, transactionId);
        transactionRepository.delete(transaction);

        // Sin la lápida, un cliente offline se queda el movimiento para siempre:
        // el delta solo sabe contar filas que existen.
        tombstoneService.record(userId, SyncEntityType.TRANSACTION, transactionId);

        log.debug("Movimiento {} eliminado por el usuario {}", transactionId, userId);
    }

    @Override
    public TransactionTotals totals(UUID userId, LocalDate from, LocalDate to) {
        validateRange(from, to);
        return transactionRepository.totals(userId, from, to);
    }

    @Override
    public Map<UUID, CategorySpending> spendingByCategory(UUID userId, TransactionType type,
                                                          LocalDate from, LocalDate to) {
        validateRange(from, to);

        // Se devuelve indexado por categoría: quien lo consume busca por id
        // (¿cuánto llevo gastado en esta categoría con límite?), y una lista le
        // obligaría a recorrerla entera por cada búsqueda.
        return transactionRepository.spendingByCategory(userId, type, from, to).stream()
                .collect(Collectors.toMap(CategorySpending::categoryId, Function.identity()));
    }

    @Override
    public BigDecimal totalByType(UUID userId, TransactionType type, LocalDate from, LocalDate to) {
        validateRange(from, to);
        return transactionRepository.totalByType(userId, type, from, to);
    }

    /**
     * Resuelve el id que trae el cliente.
     *
     * @return el movimiento que ya existía con ese id, o null si hay que crearlo
     * @throws com.numi.common.exception.ConflictException si el id es de otro usuario
     */
    private Transaction resolveClientId(UUID userId, UUID clientId) {
        if (clientId == null) {
            return null;
        }

        // findByIdAndUserId y no findById: trae la categoría con JOIN FETCH, y
        // esta entidad se devuelve tal cual al controlador, que la mapea DESPUÉS
        // de cerrarse la transacción. Con la categoría como proxy perezoso, ese
        // mapeo revienta con LazyInitializationException.
        Optional<Transaction> mine = transactionRepository.findByIdAndUserId(clientId, userId);
        if (mine.isPresent()) {
            return mine.get();
        }

        // Que no sea mío no significa que esté libre. Sin esta comprobación el
        // insert chocaría contra la PK y saldría como un 500 opaco.
        if (transactionRepository.existsById(clientId)) {
            // Mensaje genérico a propósito: confirmar de quién es el id sería
            // filtrar información. Adivinar un UUID v7 ajeno es inviable, así que
            // en la práctica esto solo lo ve un bug del cliente.
            throw new ConflictException("Ese id ya está en uso");
        }
        return null;
    }

    private void validateRange(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            // Sin esto la consulta devolvería una lista vacía y el usuario
            // pensaría que no tiene movimientos, en vez de que invirtió el rango.
            throw new BusinessRuleException("La fecha 'from' no puede ser posterior a 'to'");
        }
    }

    private void validateAmountRange(TransactionFilter filter) {
        if (filter.minAmount() != null && filter.maxAmount() != null
                && filter.minAmount().compareTo(filter.maxAmount()) > 0) {
            throw new BusinessRuleException("'minAmount' no puede ser mayor que 'maxAmount'");
        }
    }

    /** Unas notas en blanco son ausencia de notas, no una cadena de espacios. */
    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
