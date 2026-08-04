package com.numi.modules.recurring.entity;

import com.numi.common.domain.BaseEntity;
import com.numi.common.enums.Frequency;
import com.numi.common.enums.TransactionType;
import com.numi.modules.category.entity.Category;
import com.numi.modules.user.entity.User;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "recurring_transactions")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RecurringTransaction extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 10)
    private TransactionType type;

    @Column(name = "amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @Column(name = "description", nullable = false, length = 255)
    private String description;

    @Column(name = "notes", columnDefinition = "text")
    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(name = "frequency", nullable = false, length = 15)
    private Frequency frequency;

    @Column(name = "interval_count", nullable = false)
    @Builder.Default
    private Short intervalCount = 1;

    @Column(name = "start_date", nullable = false, updatable = false)
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(name = "max_occurrences")
    private Integer maxOccurrences;

    @Column(name = "occurrences_created", nullable = false)
    @Builder.Default
    private Integer occurrencesCreated = 0;

    @Column(name = "next_occurrence_date")
    private LocalDate nextOccurrenceDate;

    @Column(name = "last_generated_date")
    private LocalDate lastGeneratedDate;

    @Column(name = "auto_post", nullable = false)
    @Builder.Default
    private boolean autoPost = false;

    @Column(name = "active", nullable = false)
    @Builder.Default
    private boolean active = true;

    @OneToMany(mappedBy = "recurringTransaction", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @Builder.Default
    private List<RecurringOccurrence> occurrences = new ArrayList<>();

    public boolean isExhausted() {
        return nextOccurrenceDate == null;
    }

    public boolean isDue(LocalDate today) {
        return active && nextOccurrenceDate != null && !nextOccurrenceDate.isAfter(today);
    }

    public void addOccurrence(RecurringOccurrence occurrence) {
        occurrences.add(occurrence);
        occurrence.setRecurringTransaction(this);
    }

    public int occurrencesBetween(LocalDate from, LocalDate to) {
        if (!active || nextOccurrenceDate == null || nextOccurrenceDate.isAfter(to)) {
            return 0;
        }
        LocalDate cursor = nextOccurrenceDate.isBefore(from) ? from : nextOccurrenceDate;

        if (frequency != Frequency.WEEKLY) {
            return cursor.isAfter(to) ? 0 : 1;
        }

        int weeks = Math.max(1, intervalCount);
        int count = 0;
        for (LocalDate d = cursor; !d.isAfter(to); d = d.plusWeeks(weeks)) {
            if (endDate != null && d.isAfter(endDate)) {
                break;
            }
            count++;
        }
        return count;
    }
}
