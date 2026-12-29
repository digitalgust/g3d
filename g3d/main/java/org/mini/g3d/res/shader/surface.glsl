#define PI 3.1415926535897932384626433832795

struct Surface {
    vec3 colour;
    vec3 detail;
    vec3 emission;
    float roughness;
    float metallic;
    float ao;
};

// Return the packed blue channel for masked object materials without a second lookup.
float addLayer(inout Surface s, vec3 colour, sampler2D normalMap, vec2 uv, vec4 params, float weight, bool useBrdf) {
    vec3 n = vec3(0.0, 0.0, 1.0);
    float roughness = params.x;
    float ao = 1.0;
    float blue = 1.0;
#ifdef PACKED_TERRAIN
    const float format = 2.0;
#else
    float format = params.w;
#endif
    if (format > 0.5) {
        vec4 data = texture(normalMap, uv);
        n.xy = (data.rg * 255.0 - 128.0) / 127.0;
        if (format > 1.5) {
            n.z = sqrt(max(1.0 - dot(n.xy, n.xy), 0.0001));
            blue = data.b;
            roughness += (blue * 255.0 - 128.0) / 510.0;
            ao = data.a;
        } else {
            n.z = max((data.b * 255.0 - 128.0) / 127.0, 0.001);
        }
    }
    if (useBrdf) {
        colour = pow(colour, vec3(2.2));
        // Use the emitting surface's highlights only. Dark crust and neighbouring stone stay unlit.
        if (params.z > 0.0) {
            float peak = max(colour.r, max(colour.g, colour.b));
            s.emission += colour * (params.z * weight * smoothstep(0.03, 0.12, peak));
        }
        s.roughness += clamp(roughness, 0.18, 1.0) * weight;
        s.metallic += params.y * weight;
        s.ao += ao * weight;
    }
    s.colour += colour * weight;
    s.detail += n * weight;
    return blue;
}

// GGX distribution, correlated Smith visibility and Schlick Fresnel, as in gltfFragment.
vec3 sunBrdf(vec3 n, vec3 v, vec3 l, float nl, vec3 diffuse, vec3 f0, float roughness, float moon) {
    float nv = dot(n, v);
    if (nv <= 0.0) return (1.0 - f0) * diffuse / PI;
    vec3 h = v + l;
    h *= inversesqrt(max(dot(h, h), 0.00001));
    float nh = clamp(dot(n, h), 0.0, 1.0);
    float vh = clamp(dot(v, h), 0.0, 1.0);
    float alpha = roughness * roughness;
    float a2 = alpha * alpha;
    float d = nh * nh * (a2 - 1.0) + 1.0;
    float distribution = a2 / (PI * d * d);
    float gv = nl * sqrt(nv * nv * (1.0 - a2) + a2);
    float gl = nv * sqrt(nl * nl * (1.0 - a2) + a2);
    float vis = 0.5 / max(gv + gl, 0.0001);
    vec3 fresnel = f0 + (1.0 - f0) * pow(1.0 - vh, 5.0);
    // Only enhance the reflected main light. Keep diffuse, local lights and emission unchanged.
    // The night light itself is already blue. Desaturate the glaze to keep gold tiles cool too.
    float intensity = dot(fresnel, vec3(0.2126, 0.7152, 0.0722));
    vec3 highlight = mix(fresnel, vec3(2.0, 2.8, 1.85) * intensity, moon);
    return (1.0 - fresnel) * diffuse / PI + highlight * distribution * vis;
}

vec3 shadeMaterial(Surface s, vec3 n, vec3 v, vec3 ambientTint, float hemisphere, float shadow, float moon) {
    vec3 diffuse = s.colour * (1.0 - s.metallic);
    vec3 f0 = mix(vec3(0.04), s.colour, s.metallic);
    vec3 sun = pow(max(lightColour[0], vec3(0.0)), vec3(2.2));
    vec3 colour = ambientTint * (0.13 + 0.09 * hemisphere) * max(sun, vec3(0.03)) * diffuse * s.ao * mapAmbient();
    shadow *= cloudTransmission(pass_pos);
    colour += mapLight(pass_pos, n, v, diffuse, f0, s.roughness);
    for (int i = 0; i < MAX_LIGHT; i++) {
        if (!any(greaterThan(lightColour[i], vec3(0.0)))) continue;
        vec3 delta = lightPosition[i] - pass_pos;
        float dist = length(delta);
        vec3 l = delta / max(dist, 0.0001);
        float nl = dot(n, l);
        if (nl <= 0.0) continue;
        float att = max(dot(attenuation[i], vec3(1.0, dist, dist * dist)), 0.001);
        if (i == 0) {
            // Match the game's sun intensity convention (white light near unit diffuse).
            colour += sunBrdf(n, v, l, nl, diffuse, f0, s.roughness, moon) * sun * (PI * 0.94 * nl * shadow / att);
        } else {
            // Keep local effects inexpensive on mobile.
            colour += diffuse * (1.0 - f0) * pow(max(lightColour[i], vec3(0.0)), vec3(2.2)) * (0.72 * nl / att);
        }
    }
    colour += s.emission;
    // Soft highlight roll-off for the existing LDR framebuffer.
    vec3 excess = max(colour - 0.8, vec3(0.0));
    colour = min(colour, vec3(0.8)) + excess / (1.0 + 5.0 * excess);
    return pow(colour, vec3(1.0 / 2.2));
}

vec3 shadeLegacy(vec3 albedo, vec3 unitNormal, vec3 unitVectorToCamera, vec3 ambientTint,
                 float hemisphere, float shadow_visibility) {
    vec3 totalDiffuse = ambientTint * (0.26 + 0.10 * hemisphere)
        * max(lightColour[0], vec3(0.18));
#ifdef LEGACY_SURFACE
    vec3 totalSpecular = vec3(0.0);
#else
    shadow_visibility *= cloudTransmission(pass_pos);
    vec3 totalSpecular = mapLight(pass_pos, unitNormal, unitVectorToCamera, albedo, vec3(0.04), 0.85);
#endif

    for (int i = 0;i < MAX_LIGHT; i++) {
        if (!any(greaterThan(lightColour[i], vec3(0.0)))) continue;
        // Reuse world position instead of indexing a varying array on mobile drivers.
        vec3 toLight = lightPosition[i] - pass_pos;
        float distance = length(toLight);
        float attFactor = max(attenuation[i].x + (attenuation[i].y * distance) + (attenuation[i].z * distance * distance), 0.001);

        vec3 unitLightVector = toLight / max(distance, 0.0001);
        float nDotl = dot(unitNormal, unitLightVector);
        float lightShadow = i == 0 ? shadow_visibility : 1.0;
        float brightness = max(nDotl, 0.0) * 0.72 * lightShadow;
        totalDiffuse += brightness * lightColour[i] / attFactor;
        if (reflectivity > 0.0) {
            float spec = max(dot(reflect(-unitLightVector, unitNormal), unitVectorToCamera), 0.0);
            float damped = pow(spec, max(shineDamper, 1.0)) * smoothstep(0.0, 0.15, nDotl);
            totalSpecular += damped * reflectivity * lightShadow * lightColour[i] / attFactor;
        }
    }
    return min(totalDiffuse, vec3(1.25)) * albedo + totalSpecular;
}
