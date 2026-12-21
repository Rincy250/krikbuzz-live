package com.krikbuzz.match;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "matches")
public class CricketMatch {
    @Id
    private String id; // "demo"

    @Column(name = "team_a")
    private String teamA;

    @Column(name = "team_b")
    private String teamB;

    private Integer overs;

    private String status;

    protected CricketMatch() {}

    public String getId() { return id; }
    public String getTeamA() { return teamA; }
    public String getTeamB() { return teamB; }
    public Integer getOvers() { return overs; }
    public String getStatus() { return status; }
}
