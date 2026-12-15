package dev.mcoder.lean.common;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds a Panache where clause from optional filters; blank values are skipped.
 * `new Where().contains("name", name).equal("status", status)`
 */
public class Where {

    private final List<String> clauses = new ArrayList<>();
    private final Map<String, Object> params = new HashMap<>();

    /** Case-insensitive substring match on any of `fields`. */
    public Where contains(String value, String... fields) {
        if (value == null || value.isBlank()) return this;
        var param = "p" + params.size();
        var matches = new ArrayList<String>();
        for (var field : fields) matches.add("lower(" + field + ") like :" + param);
        clauses.add("(" + String.join(" or ", matches) + ")");
        params.put(param, "%" + value.trim().toLowerCase() + "%");
        return this;
    }

    public Where equal(String field, Object value) {
        if (value == null || value instanceof String s && s.isBlank()) return this;
        var param = "p" + params.size();
        clauses.add(field + " = :" + param);
        params.put(param, value);
        return this;
    }

    public String query() {
        return clauses.isEmpty() ? "1 = 1" : String.join(" and ", clauses);
    }

    public Map<String, Object> params() {
        return params;
    }
}
