package com.courtslot.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.time.LocalTime;

@Entity
@Table(name = "bookings")
public class Booking {
    public enum Status {
        PENDING, APPROVED, DECLINED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    private Facility facility;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    private AppUser player;

    @Column(name = "booking_date", nullable = false)
    private LocalDate date;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn
    private Court court;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private Status status;

    protected Booking() {
    }

    public Booking(Facility facility, Court court, AppUser player, LocalDate date, LocalTime startTime) {
        this.facility = facility;
        this.court = court;
        this.player = player;
        this.date = date;
        this.startTime = startTime;
        this.status = Status.PENDING;
    }

    public Long getId() {
        return id;
    }

    public Facility getFacility() {
        return facility;
    }

    public AppUser getPlayer() {
        return player;
    }

    public LocalDate getDate() {
        return date;
    }

    public LocalTime getStartTime() {
        return startTime;
    }

    public Court getCourt() {
        return court;
    }

    public Status getStatus() {
        return status;
    }

    public void assignCourt(Court court) {
        this.court = court;
    }

    public void setStatus(Status status) {
        this.status = status;
    }
}
