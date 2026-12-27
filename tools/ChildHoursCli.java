import com.cinescout.logistics.minors.ChildHours;
import com.cinescout.logistics.minors.ChildHours.Day;
import com.cinescout.logistics.minors.ChildHours.Finding;
import com.cinescout.logistics.minors.ChildHours.Licence;
import com.cinescout.logistics.minors.ChildHours.Report;
import com.cinescout.logistics.minors.ChildHours.Stretch;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads cases on stdin and writes what {@link ChildHours} makes of them on stdout, so the Python
 * reference in {@code tools/child_hours_reference.py} can be held against it over generated
 * schedules.
 *
 * <p>A line protocol rather than JSON, because this file has to compile with plain {@code javac}
 * and nothing on the classpath but {@code ChildHours} itself, which has no dependencies.
 *
 * <pre>
 * CASE  id|dob|licenceSentOrDash|paid01|priorDays|missesSchool01|childrenPerChaperone
 * DAY   id|date|presentFrom|presentTo|perfFrom-perfTo,...|breakFrom-breakTo,...|schoolDay01|tuitionMins,...|separate01|sameVenue01
 * </pre>
 *
 * <p>Empty lists are written as a single dash. Output is one line per finding:
 * {@code OUT id|SEVERITY|dateOrDash|regulation}, then {@code END id|licensable01|clear01}.
 */
public final class ChildHoursCli {

    private ChildHoursCli() {
    }

    public static void main(String[] args) throws Exception {
        Map<String, Licence> licences = new LinkedHashMap<>();
        Map<String, List<Day>> days = new LinkedHashMap<>();
        Map<String, LocalDate> births = new LinkedHashMap<>();

        try (BufferedReader in = new BufferedReader(new InputStreamReader(System.in))) {
            String line;
            while ((line = in.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                String[] head = line.split("\t", 2);
                String[] f = head[1].split("\\|", -1);
                String id = f[0];
                if (head[0].equals("CASE")) {
                    births.put(id, LocalDate.parse(f[1]));
                    licences.put(id, new Licence(
                            f[2].equals("-") ? null : LocalDate.parse(f[2]),
                            f[3].equals("1"),
                            Integer.parseInt(f[4]),
                            f[5].equals("1"),
                            Integer.parseInt(f[6])));
                    days.computeIfAbsent(id, k -> new ArrayList<>());
                } else if (head[0].equals("DAY")) {
                    days.computeIfAbsent(id, k -> new ArrayList<>()).add(new Day(
                            LocalDate.parse(f[1]),
                            new Stretch(LocalTime.parse(f[2]), LocalTime.parse(f[3])),
                            stretches(f[4]),
                            stretches(f[5]),
                            f[6].equals("1"),
                            minutes(f[7]),
                            f[8].equals("1"),
                            f[9].equals("1")));
                }
            }
        }

        StringBuilder out = new StringBuilder();
        for (String id : births.keySet()) {
            Report report = ChildHours.check(births.get(id), days.get(id), licences.get(id));
            for (Finding finding : report.findings()) {
                out.append("OUT ").append(id).append('|').append(finding.severity()).append('|')
                        .append(finding.date() == null ? "-" : finding.date()).append('|')
                        .append(finding.regulation()).append('\n');
            }
            out.append("END ").append(id).append('|').append(report.licensable() ? 1 : 0)
                    .append('|').append(report.clear() ? 1 : 0).append('\n');
        }
        System.out.print(out);
    }

    private static List<Stretch> stretches(String field) {
        List<Stretch> parsed = new ArrayList<>();
        if (field.equals("-") || field.isEmpty()) {
            return parsed;
        }
        for (String part : field.split(",")) {
            String[] ends = part.split("-");
            parsed.add(new Stretch(LocalTime.parse(ends[0]), LocalTime.parse(ends[1])));
        }
        return parsed;
    }

    private static List<Integer> minutes(String field) {
        List<Integer> parsed = new ArrayList<>();
        if (field.equals("-") || field.isEmpty()) {
            return parsed;
        }
        for (String part : field.split(",")) {
            parsed.add(Integer.parseInt(part));
        }
        return parsed;
    }
}
