package nz.ac.aut.pdc.p2;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.LocalDate;
import java.util.*;

/** JDBC primitives for targeted DAOs. The caller owns the connection and transaction. */
final class Sql {
    private Sql() {}

    static int update(Connection c, String sql, Object... args) throws SQLException {
        try (PreparedStatement ps = statement(c, sql, args)) { return ps.executeUpdate(); }
    }

    static List<Map<String,Object>> rows(Connection c, String sql, Object... args) throws SQLException {
        try (PreparedStatement ps = statement(c, sql, args); ResultSet rs = ps.executeQuery()) {
            var result = new ArrayList<Map<String,Object>>();
            ResultSetMetaData md = rs.getMetaData();
            while (rs.next()) {
                var row = new LinkedHashMap<String,Object>();
                for (int i = 1; i <= md.getColumnCount(); i++) {
                    Object value = switch (md.getColumnType(i)) {
                        case Types.CLOB -> rs.getString(i);
                        case Types.BLOB -> rs.getBytes(i);
                        case Types.TIMESTAMP -> rs.getTimestamp(i, utc());
                        default -> rs.getObject(i);
                    };
                    row.put(md.getColumnLabel(i).toUpperCase(Locale.ROOT), value);
                }
                result.add(row);
            }
            return result;
        }
    }

    static Map<String,Object> one(Connection c, String sql, Object... args) throws SQLException {
        var rows = rows(c, sql, args);
        if (rows.size() > 1) throw new SQLException("Expected a single record");
        return rows.isEmpty() ? Map.of() : rows.get(0);
    }

    static long count(Connection c,String sql,Object... args) throws SQLException {
        return ((Number) one(c,sql,args).values().iterator().next()).longValue();
    }

    static long balance(Connection c,String barcode,String position) throws SQLException {
        return count(c,"SELECT COALESCE(SUM(CAST(s.quantity_delta AS BIGINT)),0) FROM stock_entry s "
                +"JOIN doc_line l ON l.line_id=s.source_line_id WHERE l.barcode=? AND s.position=?",barcode,position);
    }

    static PreparedStatement statement(Connection c,String sql,Object... args) throws SQLException {
        PreparedStatement ps = c.prepareStatement(sql);
        try {
            for (int i=0; i<args.length; i++) {
                Object value=args[i];
                if (value instanceof LocalDate date) ps.setDate(i+1,java.sql.Date.valueOf(date));
                else if (value instanceof Timestamp time) ps.setTimestamp(i+1,time,utc());
                else if (value instanceof byte[] bytes) ps.setBytes(i+1,bytes);
                else ps.setObject(i+1,value);
            }
            return ps;
        } catch(SQLException e) { ps.close(); throw e; }
    }

    static Calendar utc() { return Calendar.getInstance(TimeZone.getTimeZone("UTC")); }

    static void schema(Connection c) throws SQLException,IOException {
        try(var stream=Objects.requireNonNull(Sql.class.getResourceAsStream("store.sql"));
            var st=c.createStatement()) {
            String script=new String(stream.readAllBytes(),StandardCharsets.UTF_8);
            for(String ddl:script.split(";")) if(!ddl.isBlank()) st.executeUpdate(ddl);
        }
    }
}
