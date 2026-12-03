package com.mojinga.engine;

import com.mojinga.search.Hit;
import com.mojinga.search.Http;
import com.mojinga.search.Query;

import java.util.List;

final class Found extends Engine {
    Found(String id, String name, double weight, boolean ownIndex) {
        super(id, name, weight, ownIndex);
    }

    @Override
    public boolean passive() {
        return true;
    }

    @Override
    public boolean hidden() {
        return true;
    }

    @Override
    public List<Hit> search(Query q, Http http) {
        return list();
    }
}
