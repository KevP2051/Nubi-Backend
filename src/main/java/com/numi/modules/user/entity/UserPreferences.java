package com.numi.modules.user.entity;

import com.numi.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.ZoneId;

@Entity
@Table(name = "user_preferences")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UserPreferences extends BaseEntity {

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(name = "currency", nullable = false, length = 3)
    @Builder.Default
    private String currency = "COP";

    @Column(name = "locale", nullable = false, length = 10)
    @Builder.Default
    private String locale = "es-CO";

    @Column(name = "timezone", nullable = false, length = 50)
    @Builder.Default
    private String timezone = "America/Bogota";

    @Enumerated(EnumType.STRING)
    @Column(name = "week_start_day", nullable = false, length = 10)
    @Builder.Default
    private WeekStartDay weekStartDay = WeekStartDay.MONDAY;

    @Column(name = "month_start_day", nullable = false)
    @Builder.Default
    private Short monthStartDay = 1;

    @Enumerated(EnumType.STRING)
    @Column(name = "theme", nullable = false, length = 10)
    @Builder.Default
    private Theme theme = Theme.SYSTEM;

    public ZoneId zoneId() {
        return ZoneId.of(timezone);
    }

    public static UserPreferences defaultsFor(User user) {
        UserPreferences prefs = UserPreferences.builder().build();
        prefs.setUser(user);
        return prefs;
    }
}
