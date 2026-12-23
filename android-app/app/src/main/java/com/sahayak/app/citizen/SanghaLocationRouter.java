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
     * Finds the nearest/best-matching approved and active Sangha to the given assistance request
     * using Pincode, Locality/City/District, and Haversine GPS distance.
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

        String reqPin = extractPincode(
                request != null ? request.pincode : null,
                request != null ? request.houseAddress : null
        );
        String reqLoc = safeLower(request != null ? request.locality : null);
        String reqCity = safeLower(request != null ? request.city : null);
        String reqDist = safeLower(request != null ? request.district : null);

        double reqLat = request != null && request.latitude != null ? request.latitude : 0.0;
        double reqLng = request != null && request.longitude != null ? request.longitude : 0.0;
        if (!hasValidCoords(reqLat, reqLng) && request != null) {
            double[] resolvedReq = {0.0, 0.0};
            resolveCoordinates(
                    safeStr(request.houseAddress),
                    safeStr(request.locality),
                    safeStr(request.city),
                    safeStr(request.district),
                    resolvedReq
            );
            reqLat = resolvedReq[0];
            reqLng = resolvedReq[1];
        }

        class SanghaCandidate {
            final Sangha sangha;
            final int matchTier; // Lower is better: 0=exact pincode, 1=same locality, 2=same city, 3=GPS/district, 4=fallback
            final double distanceKm;
            final long pinDiff;

            SanghaCandidate(Sangha sangha, int matchTier, double distanceKm, long pinDiff) {
                this.sangha = sangha;
                this.matchTier = matchTier;
                this.distanceKm = distanceKm;
                this.pinDiff = pinDiff;
            }
        }

        List<SanghaCandidate> candidates = new ArrayList<>();

        for (Sangha sangha : eligibleSanghas) {
            String sanghaPin = extractPincode(sangha.getPincode(), sangha.getFullAddress());
            String sanghaLoc = safeLower(sangha.getLocality());
            String sanghaCity = safeLower(sangha.getCity());
            String sanghaDist = safeLower(sangha.getDistrict());
            String sanghaAddr = safeLower(sangha.getFullAddress());

            double sanghaLat = sangha.getLatitude();
            double sanghaLng = sangha.getLongitude();
            if (!hasValidCoords(sanghaLat, sanghaLng)) {
                double[] resolvedSangha = {0.0, 0.0};
                resolveCoordinates(
                        safeStr(sangha.getFullAddress()),
                        safeStr(sangha.getLocality()),
                        safeStr(sangha.getCity()),
                        safeStr(sangha.getDistrict()),
                        resolvedSangha
                );
                sanghaLat = resolvedSangha[0];
                sanghaLng = resolvedSangha[1];
            }

            boolean bothHaveCoords = hasValidCoords(reqLat, reqLng) && hasValidCoords(sanghaLat, sanghaLng);
            double distKm = bothHaveCoords
                    ? calculateHaversineDistanceKm(reqLat, reqLng, sanghaLat, sanghaLng)
                    : Double.MAX_VALUE;

            boolean exactPin = !reqPin.isEmpty() && reqPin.equals(sanghaPin);
            boolean sameLocality = !reqLoc.isEmpty()
                    && (reqLoc.equals(sanghaLoc) || (!sanghaLoc.isEmpty() && (sanghaLoc.contains(reqLoc) || reqLoc.contains(sanghaLoc))) || sanghaAddr.contains(reqLoc));
            boolean sameCity = !reqCity.isEmpty()
                    && (reqCity.equals(sanghaCity) || (!sanghaCity.isEmpty() && (sanghaCity.contains(reqCity) || reqCity.contains(sanghaCity))));
            boolean sameDistrict = !reqDist.isEmpty() && reqDist.equals(sanghaDist);

            int tier;
            if (exactPin) {
                tier = 0;
            } else if (sameLocality) {
                tier = 1;
            } else if (sameCity) {
                tier = 2;
            } else if (bothHaveCoords || sameDistrict) {
                tier = 3;
            } else {
                tier = 4;
            }

            long pinDiff = computePinDiff(reqPin, sanghaPin);
            candidates.add(new SanghaCandidate(sangha, tier, distKm, pinDiff));
        }

        candidates.sort((a, b) -> {
            int tierCmp = Integer.compare(a.matchTier, b.matchTier);
            if (tierCmp != 0) return tierCmp;

            int distCmp = Double.compare(a.distanceKm, b.distanceKm);
            if (distCmp != 0) return distCmp;

            return Long.compare(a.pinDiff, b.pinDiff);
        });

        SanghaCandidate best = candidates.get(0);
        double reportedDist = best.distanceKm < Double.MAX_VALUE ? best.distanceKm : 0.0;
        return new SanghaMatchResult(best.sangha.getSanghaId(), best.sangha.getName(), reportedDist);
    }

    private static boolean hasValidCoords(double lat, double lng) {
        return lat != 0.0 && lng != 0.0 && Math.abs(lat) <= 90.0 && Math.abs(lng) <= 180.0;
    }

    private static String safeStr(String s) {
        return s != null ? s : "";
    }

    private static String safeLower(String s) {
        return s != null ? s.trim().toLowerCase(Locale.ROOT) : "";
    }

    private static String extractPincode(String explicitPin, String addressFallback) {
        if (explicitPin != null) {
            String digits = explicitPin.replaceAll("[^0-9]", "");
            if (digits.length() == 6) return digits;
        }
        if (addressFallback != null) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\b(\\d{6})\\b").matcher(addressFallback);
            if (m.find() && m.group(1) != null) return m.group(1);
        }
        return "";
    }

    private static long computePinDiff(String pinA, String pinB) {
        if (pinA.length() == 6 && pinB.length() == 6) {
            try {
                return Math.abs(Long.parseLong(pinA) - Long.parseLong(pinB));
            } catch (NumberFormatException ignored) {}
        }
        return Long.MAX_VALUE;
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
