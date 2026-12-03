package com.eclanarena.subteam;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Document("subteams")
public class Subteam {
    @Id
    public String id;
    public String clanId;
    public String name;
    public String slug;
    public List<String> captainIds = new ArrayList<>();
    public Instant createdAt;
}
