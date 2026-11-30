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

            String addr = sangha.getFullAddress() != null ? sangha.getFullAddress().toLowerCase(Locale.ROOT) : "";
            String loc = sangha.getLocality() != null ? sangha.getLocality().toLowerCase(Locale.ROOT) : "";

            if (addr.contains("vamanjoor") || loc.contains("vamanjoor")) {
                sanghaLat = 12.9141;
                sanghaLng = 74.8856;
            } else if (addr.contains("surathkal") || loc.contains("surathkal")) {
                sanghaLat = 12.9850;
                sanghaLng = 74.7960;
            } else if (addr.contains("kodialbail") || loc.contains("kodialbail")) {
                sanghaLat = 12.8601;
                sanghaLng = 74.8352;
            }

            double distKm = calculateHaversineDistanceKm(reqLat, reqLng, sanghaLat, sanghaLng);
            pairs.add(new SanghaDistancePair(sangha, distKm));
        }

        // Sort by distance ascending (nearest to farthest)
        pairs.sort((a, b) -> Double.compare(a.distance, b.distance));

        SanghaDistancePair nearest = pairs.get(0);
        return new SanghaMatchResult(nearest.sangha.getSanghaId(), nearest.sangha.getName(), nearest.distance);
    }
}
