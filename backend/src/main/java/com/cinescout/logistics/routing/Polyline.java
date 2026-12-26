package com.cinescout.logistics.routing;

import com.cinescout.logistics.GeoPoint;

import java.util.ArrayList;
import java.util.List;

/**
 * Decodes the encoded-polyline format OSRM returns a route's shape in.
 *
 * <p>The format stores each point as an offset from the one before, in hundred-thousandths of a
 * degree, zig-zag encoded into six-bit chunks and shifted into printable ASCII. It is worth having
 * because the alternative — asking OSRM for GeoJSON — roughly triples the response for a route that
 * can run to thousands of points, and the decoding is twenty lines.
 *
 * <p>Pure: no Spring, no network.
 */
public final class Polyline {

    private Polyline() {
    }

    /**
     * Decodes a precision-5 polyline, which is what OSRM's {@code geometries=polyline} returns.
     *
     * @return the points in order, or an empty list for null or empty input
     * @throws IllegalArgumentException if the string is not a valid polyline
     */
    public static List<GeoPoint> decode(String encoded) {
        return decode(encoded, 1e5);
    }

    /** Decodes a precision-6 polyline ({@code geometries=polyline6}). */
    public static List<GeoPoint> decode6(String encoded) {
        return decode(encoded, 1e6);
    }

    private static List<GeoPoint> decode(String encoded, double scale) {
        List<GeoPoint> points = new ArrayList<>();
        if (encoded == null || encoded.isEmpty()) {
            return points;
        }
        int index = 0;
        long latitude = 0;
        long longitude = 0;
        while (index < encoded.length()) {
            int[] read = number(encoded, index);
            latitude += read[0];
            index = read[1];
            read = number(encoded, index);
            longitude += read[0];
            index = read[1];
            double lat = latitude / scale;
            double lon = longitude / scale;
            // A rounding error at the edge of the world would otherwise throw out the whole route.
            if (lat < -90 || lat > 90 || lon < -180 || lon > 180) {
                throw new IllegalArgumentException("Polyline leaves the globe at point " + points.size());
            }
            points.add(new GeoPoint(lat, lon));
        }
        return points;
    }

    /**
     * Encodes points back to a precision-5 polyline, so a route's shape can be kept in the cache
     * as compactly as the router sent it.
     *
     * <p>Round-trips to within the format's own precision: a hundred-thousandth of a degree is
     * about a metre of latitude, which is finer than any routing geometry is drawn to anyway.
     */
    public static String encode(List<GeoPoint> points) {
        StringBuilder out = new StringBuilder();
        long latitude = 0;
        long longitude = 0;
        for (GeoPoint point : points) {
            long lat = Math.round(point.latitude() * 1e5);
            long lon = Math.round(point.longitude() * 1e5);
            write(out, lat - latitude);
            write(out, lon - longitude);
            latitude = lat;
            longitude = lon;
        }
        return out.toString();
    }

    private static void write(StringBuilder out, long difference) {
        long value = difference < 0 ? ~(difference << 1) : difference << 1;
        while (value >= 0x20) {
            out.append((char) ((0x20 | (int) (value & 0x1f)) + 63));
            value >>= 5;
        }
        out.append((char) ((int) value + 63));
    }

    /** @return the signed value, then the index just past it */
    private static int[] number(String encoded, int index) {
        int result = 0;
        int shift = 0;
        int chunk;
        do {
            if (index >= encoded.length()) {
                throw new IllegalArgumentException("Polyline ends in the middle of a number");
            }
            chunk = encoded.charAt(index++) - 63;
            if (chunk < 0 || chunk > 63) {
                throw new IllegalArgumentException("Polyline holds a character it cannot: " + encoded.charAt(index - 1));
            }
            result |= (chunk & 0x1f) << shift;
            shift += 5;
            if (shift > 30) {
                throw new IllegalArgumentException("Polyline holds a number too long to be a coordinate");
            }
        } while (chunk >= 0x20);
        // The low bit is the sign, and a negative value was stored as its one's complement.
        return new int[]{(result & 1) != 0 ? ~(result >> 1) : result >> 1, index};
    }
}
