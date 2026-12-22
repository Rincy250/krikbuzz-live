package com.krikbuzz.match;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/** Invented players, in batting order. The last five also bowl. */
public class Squads {
    private static final Map<String, List<String>> TEAMS = Map.of(
            "Hyderabad Hawks", List.of("Arjun Velpula", "Kiran Nomula", "Rohan Telkar", "Sai Gadde",
                    "Nikhil Munagala", "Varun Pasula", "Tarun Bikkina", "Manoj Kethavath",
                    "Imran Sayeed", "Joel Pakala", "Dev Chintala"),
            "Mumbai Mariners", List.of("Aditya Karnikar", "Yash Mhaskar", "Omkar Salunke", "Neel Dabholkar",
                    "Farhan Merchant", "Pratik Gawde", "Soham Vartak", "Ryan Fernandes",
                    "Karan Thakkar", "Vikram Bhoir", "Tejas Lokhande"));

    private Squads() {}

    public static List<String> of(String team) {
        List<String> squad = TEAMS.get(team);
        if (squad != null) return squad;
        return IntStream.rangeClosed(1, 11).mapToObj(n -> team + " Player " + n).toList();
    }
}
