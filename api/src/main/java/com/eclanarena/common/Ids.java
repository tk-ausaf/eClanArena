package com.eclanarena.common;

import org.bson.types.ObjectId;

public final class Ids {
    private Ids() {}

    public static boolean valid(String id) {
        return id != null && ObjectId.isValid(id);
    }

    public static String require(String id, String what) {
        if (!valid(id)) throw ApiException.notFound(what);
        return id;
    }
}
