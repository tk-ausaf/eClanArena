package com.eclanarena.user;

/** Embedded Elo state for players and clans. Everyone starts at 1200. */
public class Elo {
    public static final double START = 1200.0;
    public static final int PROVISIONAL_GAMES = 5;

    public double rating = START;
    public int games;

    public Elo() {}

    public Elo(double rating, int games) {
        this.rating = rating;
        this.games = games;
    }

    public boolean provisional() {
        return games < PROVISIONAL_GAMES;
    }

    public int rounded() {
        return (int) Math.round(rating);
    }
}
