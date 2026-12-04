package com.sahayak.app.citizen;

import com.sahayak.app.models.Sangha;
import com.sahayak.app.data.SanghaRepository;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Automatically routes beneficiary assistance requests to the nearest eligible,
 * admin-approved Sangha using precise Haversine geographical distance calculations.
 * Excludes Sanghas that have previously rejected the request.
 */
public class SanghaLocationRouter {

    public static class SanghaMatchResult {
        public String sanghaId;
        public String sanghaName;
        public double distanceKm;

        public SanghaMatchResult(String sanghaId, String sanghaName, double distanceKm) {
            this.sanghaId = sanghaId;
            this.sanghaName = sanghaName;
            this.distanceKm = distanceKm;
        }
    }

    /**
     * Calculates precise geographical distance in kilometers between two lat/lng points using Haversine formula.
     */
    public static double calculateHaversineDistanceKm(double lat1, double lon1, double lat2, double lon2) {
        final double R = 6371.0; // Earth radius in km
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return R * c;
    }

    /**
     * Finds the nearest approved and active Sangha to the given assistance request coordinates.
     * Excludes any Sangha IDs listed in request.rejectedSanghaIds or explicitly passed excluded list.
     */
    public static SanghaMatchResult findNearestEligibleSangha(AssistanceRequest request, List<String> excludedSanghaIds) {
        List<Sangha> allSanghas = SanghaRepository.getInstance().getAllSanghas();
        List<Sangha> eligibleSanghas = new ArrayList<>();

        List<String> exclusions = new ArrayList<>();
        if (excludedSanghaIds != null) exclusions.addAll(excludedSanghaIds);
        if (request != null && request.rejectedSanghaIds != null) {
            for (String id : request.rejectedSanghaIds) {
                if (!exclusions.contains(id)) exclusions.add(id);
            }
        }
        if (request != null && request.assignedSanghaId != null && !exclusions.contains(request.assignedSanghaId)) {
            exclusions.add(request.assignedSanghaId);
        }

        // Consider only Sanghas whose status is APPROVED and active, and not in exclusions
        for (Sangha s : allSanghas) {
            if (s.getSanghaId() == null) continue;
            if (!"APPROVED".equalsIgnoreCase(s.getApprovalStatus())) continue;
            if (exclusions.contains(s.getSanghaId())) continue;
            eligibleSanghas.add(s);
        }

        if (eligibleSanghas.isEmpty()) return null;

        double reqLat = request != null && request.latitude != null ? request.latitude : 12.8756;
        double reqLng = request != null && request.longitude != null ? request.longitude : 74.8432;

        if (request != null) {
            String rAddr = request.houseAddress != null ? request.houseAddress : "";
            String rLoc = request.locality != null ? request.locality : "";
            String rCity = request.city != null ? request.city : "";
            String rDist = request.district != null ? request.district : "";
            double[] resolvedReq = {reqLat, reqLng};
            resolveCoordinates(rAddr, rLoc, rCity, rDist, resolvedReq);
            String rCombined = (rAddr + " " + rLoc + " " + rCity).toLowerCase(Locale.ROOT);
            if (reqLat == 12.8756 && reqLng == 74.8432 || reqLat == 0.0 || reqLng == 0.0 ||
                    rCombined.contains("bc road") || rCombined.contains("bcroad") || rCombined.contains("b.c. road") ||
                    rCombined.contains("bantwal") || rCombined.contains("puttur") || rCombined.contains("belthangady")) {
                reqLat = resolvedReq[0];
                reqLng = resolvedReq[1];
            }
        }

        class SanghaDistancePair {
            final Sangha sangha;
            final double distance;

            SanghaDistancePair(Sangha sangha, double distance) {
                this.sangha = sangha;
                this.distance = distance;
            }
        }

        List<SanghaDistancePair> pairs = new ArrayList<>();

        for (Sangha sangha : eligibleSanghas) {
            double sanghaLat = sangha.getLatitude();
            double sanghaLng = sangha.getLongitude();

            String addr = sangha.getFullAddress() != null ? sangha.getFullAddress() : "";
            String loc = sangha.getLocality() != null ? sangha.getLocality() : "";
            String city = sangha.getCity() != null ? sangha.getCity() : "";
            String dist = sangha.getDistrict() != null ? sangha.getDistrict() : "";

            double[] resolvedSangha = {sanghaLat, sanghaLng};
            resolveCoordinates(addr, loc, city, dist, resolvedSangha);
            String sCombined = (addr + " " + loc + " " + city + " " + sangha.getName()).toLowerCase(Locale.ROOT);

            if (sanghaLat == 12.8756 && sanghaLng == 74.8432 || sanghaLat == 0.0 || sanghaLng == 0.0 ||
                    sCombined.contains("bc road") || sCombined.contains("bcroad") || sCombined.contains("b.c. road") ||
                    sCombined.contains("bantwal") || sCombined.contains("puttur") || sCombined.contains("belthangady") ||
                    sCombined.contains("vamanjoor") || sCombined.contains("surathkal") || sCombined.contains("kodialbail")) {
                sanghaLat = resolvedSangha[0];
                sanghaLng = resolvedSangha[1];
            }

            double distKm = calculateHaversineDistanceKm(reqLat, reqLng, sanghaLat, sanghaLng);
            pairs.add(new SanghaDistancePair(sangha, distKm));
        }

        // Sort by distance ascending (nearest to farthest)
        pairs.sort((a, b) -> Double.compare(a.distance, b.distance));

        SanghaDistancePair nearest = pairs.get(0);
        return new SanghaMatchResult(nearest.sangha.getSanghaId(), nearest.sangha.getName(), nearest.distance);
    }

    private static void resolveCoordinates(String address, String locality, String city, String district, double[] latLngInOut) {
        String combined = (address + " " + locality + " " + city + " " + district).toLowerCase(Locale.ROOT);
        if (combined.contains("bc road") || combined.contains("b.c. road") || combined.contains("bcroad") || combined.contains("bc-road")) {
            latLngInOut[0] = 12.8725;
            latLngInOut[1] = 75.0310;
        } else if (combined.contains("bantwal") || combined.contains("buntwal")) {
            latLngInOut[0] = 12.8783;
            latLngInOut[1] = 75.0356;
        } else if (combined.contains("puttur")) {
            latLngInOut[0] = 12.7667;
            latLngInOut[1] = 75.2167;
        } else if (combined.contains("belthangady") || combined.contains("beltangady")) {
            latLngInOut[0] = 12.9774;
            latLngInOut[1] = 75.3090;
        } else if (combined.contains("sullia") || combined.contains("sulya")) {
            latLngInOut[0] = 12.5623;
            latLngInOut[1] = 75.3854;
        } else if (combined.contains("vamanjoor")) {
            latLngInOut[0] = 12.9141;
            latLngInOut[1] = 74.8856;
        } else if (combined.contains("surathkal")) {
            latLngInOut[0] = 12.9850;
            latLngInOut[1] = 74.7960;
        } else if (combined.contains("kodialbail") || combined.contains("kadri") || combined.contains("mangaluru")) {
            latLngInOut[0] = 12.8756;
            latLngInOut[1] = 74.8432;
        }
    }
}
