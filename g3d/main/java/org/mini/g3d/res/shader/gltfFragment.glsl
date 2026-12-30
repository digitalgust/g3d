//
// This fragment shader defines a reference implementation for Physically Based Shading of
// a microfacet surface material defined by a glTF model.
//
// References:
// [1] Real Shading in Unreal Engine 4
//     http://blog.selfshadow.com/publications/s2013-shading-course/karis/s2013_pbs_epic_notes_v2.pdf
// [2] Physically Based Shading at Disney
//     http://blog.selfshadow.com/publications/s2012-shading-course/burley/s2012_pbs_disney_brdf_notes_v3.pdf
// [3] README.md - Environment Maps
//     https://github.com/KhronosGroup/glTF-WebGL-PBR/#environment-maps
// [4] "An Inexpensive BRDF Model for Physically based Rendering" by Christophe Schlick
//     https://www.cs.virginia.edu/~jdl/bib/appearance/analytic%20models/schlick94b.pdf

#ifdef USE_TEX_LOD
#extension GL_EXT_shader_texture_lod: enable
#endif

//#extension GL_OES_standard_derivatives : enable

#ifdef USE_HDR
#extension GL_OES_texture_float : enable
#extension GL_OES_texture_float_linear : enable
#endif

//BEGIN tonemapping.glsl////////////////////////////
precision highp float;
uniform float u_Exposure;
flat in vec2 v_AtlasOffset;
flat in vec4 v_InstanceGlow;
flat in vec2 v_HitFlash;

out vec4 fragColor;

const float GAMMA = 2.2;
const float INV_GAMMA = 1.0 / GAMMA;

// linear to sRGB approximation
// see http://chilliant.blogspot.com/2012/08/srgb-approximations-for-hlsl.html
vec3 LINEARtoSRGB(vec3 color)
{
    return pow(color, vec3(INV_GAMMA));
}

// sRGB to linear approximation
// see http://chilliant.blogspot.com/2012/08/srgb-approximations-for-hlsl.html
vec4 SRGBtoLINEAR(vec4 srgbIn)
{
    return vec4(pow(srgbIn.xyz, vec3(GAMMA)), srgbIn.w);
}

// Uncharted 2 tone map
// see: http://filmicworlds.com/blog/filmic-tonemapping-operators/
vec3 toneMapUncharted2Impl(vec3 color)
{
    const float A = 0.15;
    const float B = 0.50;
    const float C = 0.10;
    const float D = 0.20;
    const float E = 0.02;
    const float F = 0.30;
    return ((color*(A*color+C*B)+D*E)/(color*(A*color+B)+D*F))-E/F;
}

vec3 toneMapUncharted(vec3 color)
{
    const float W = 11.2;
    color = toneMapUncharted2Impl(color * 2.0);
    vec3 whiteScale = 1.0 / toneMapUncharted2Impl(vec3(W));
    return LINEARtoSRGB(color * whiteScale);
}

// Hejl Richard tone map
// see: http://filmicworlds.com/blog/filmic-tonemapping-operators/
vec3 toneMapHejlRichard(vec3 color)
{
    color = max(vec3(0.0), color - vec3(0.004));
    return (color*(6.2*color+.5))/(color*(6.2*color+1.7)+0.06);
}

// ACES tone map
// see: https://knarkowicz.wordpress.com/2016/01/06/aces-filmic-tone-mapping-curve/
vec3 toneMapACES(vec3 color)
{
    const float A = 2.51;
    const float B = 0.03;
    const float C = 2.43;
    const float D = 0.59;
    const float E = 0.14;
    return LINEARtoSRGB(clamp((color * (A * color + B)) / (color * (C * color + D) + E), 0.0, 1.0));
}

vec3 toneMap(vec3 color)
{
    color *= u_Exposure;

    #ifdef TONEMAP_UNCHARTED
    return toneMapUncharted(color);
    #endif

    #ifdef TONEMAP_HEJLRICHARD
    return toneMapHejlRichard(color);
    #endif

    #ifdef TONEMAP_ACES
    return toneMapACES(color);
    #endif

    return LINEARtoSRGB(color);
}

//BEGIN textures.glsl////////////////////////////////
in vec2 v_UVCoord1;
in vec2 v_UVCoord2;

// 贴图拆分相关参数
#ifdef HAS_NORMAL_MAP
uniform sampler2D u_NormalSampler;
uniform float u_NormalScale;
uniform int u_NormalUVSet;
uniform mat3 u_NormalUVTransform;
#endif

uniform vec3 u_EmissiveFactor;
#ifdef HAS_EMISSIVE_MAP
uniform sampler2D u_EmissiveSampler;
uniform int u_EmissiveUVSet;
uniform mat3 u_EmissiveUVTransform;
#endif

#ifdef HAS_OCCLUSION_MAP
uniform sampler2D u_OcclusionSampler;
uniform int u_OcclusionUVSet;
uniform float u_OcclusionStrength;
uniform mat3 u_OcclusionUVTransform;
#endif

// Metallic Roughness Material
#ifdef HAS_BASE_COLOR_MAP
uniform sampler2D u_BaseColorSampler;
uniform int u_BaseColorUVSet;
uniform mat3 u_BaseColorUVTransform;
#endif

#ifdef HAS_METALLIC_ROUGHNESS_MAP
uniform sampler2D u_MetallicRoughnessSampler;
uniform int u_MetallicRoughnessUVSet;
uniform mat3 u_MetallicRoughnessUVTransform;
#endif

// Specular Glossiness Material
#ifdef HAS_DIFFUSE_MAP
uniform sampler2D u_DiffuseSampler;
uniform int u_DiffuseUVSet;
uniform mat3 u_DiffuseUVTransform;
#endif

#ifdef HAS_SPECULAR_GLOSSINESS_MAP
uniform sampler2D u_SpecularGlossinessSampler;
uniform int u_SpecularGlossinessUVSet;
uniform mat3 u_SpecularGlossinessUVTransform;
#endif

// IBL
#ifdef USE_IBL
uniform samplerCube u_DiffuseEnvSampler;
uniform samplerCube u_SpecularEnvSampler;
uniform sampler2D u_brdfLUT;
#endif

// 辅助函数：根据网格大小和帧索引调整UV坐标
vec2 getNormalUV()
{
    vec3 uv = vec3(v_UVCoord1, 1.0);
    #ifdef HAS_NORMAL_MAP
    uv.xy = u_NormalUVSet < 1 ? v_UVCoord1 : v_UVCoord2;
    #ifdef HAS_NORMAL_UV_TRANSFORM
    uv *= u_NormalUVTransform;
    #endif
    #endif
    // 使用实例ID调整UV
    return uv.xy + v_AtlasOffset;
}

vec2 getEmissiveUV()
{
    vec3 uv = vec3(v_UVCoord1, 1.0);
    #ifdef HAS_EMISSIVE_MAP
    uv.xy = u_EmissiveUVSet < 1 ? v_UVCoord1 : v_UVCoord2;
    #ifdef HAS_EMISSIVE_UV_TRANSFORM
    uv *= u_EmissiveUVTransform;
    #endif
    #endif

    // 使用实例ID调整UV
    return uv.xy + v_AtlasOffset;
}

vec2 getOcclusionUV()
{
    vec3 uv = vec3(v_UVCoord1, 1.0);
    #ifdef HAS_OCCLUSION_MAP
    uv.xy = u_OcclusionUVSet < 1 ? v_UVCoord1 : v_UVCoord2;
    #ifdef HAS_OCCLSION_UV_TRANSFORM
    uv *= u_OcclusionUVTransform;
    #endif
    #endif
    // 使用实例ID调整UV
    return uv.xy + v_AtlasOffset;
}

vec2 getBaseColorUV()
{
    vec3 uv = vec3(v_UVCoord1, 1.0);
    #ifdef HAS_BASE_COLOR_MAP
    uv.xy = u_BaseColorUVSet < 1 ? v_UVCoord1 : v_UVCoord2;
    #ifdef HAS_BASECOLOR_UV_TRANSFORM
    uv *= u_BaseColorUVTransform;
    #endif
    #endif
    // 使用实例ID调整UV
    return uv.xy + v_AtlasOffset;
}

vec2 getMetallicRoughnessUV()
{
    vec3 uv = vec3(v_UVCoord1, 1.0);
    #ifdef HAS_METALLIC_ROUGHNESS_MAP
    uv.xy = u_MetallicRoughnessUVSet < 1 ? v_UVCoord1 : v_UVCoord2;
    #ifdef HAS_METALLICROUGHNESS_UV_TRANSFORM
    uv *= u_MetallicRoughnessUVTransform;
    #endif
    #endif
    // 使用实例ID调整UV
    return uv.xy + v_AtlasOffset;
}

vec2 getSpecularGlossinessUV()
{
    vec3 uv = vec3(v_UVCoord1, 1.0);
    #ifdef HAS_SPECULAR_GLOSSINESS_MAP
    uv.xy = u_SpecularGlossinessUVSet < 1 ? v_UVCoord1 : v_UVCoord2;
    #ifdef HAS_SPECULARGLOSSINESS_UV_TRANSFORM
    uv *= u_SpecularGlossinessUVTransform;
    #endif
    #endif
    // 使用实例ID调整UV
    return uv.xy + v_AtlasOffset;
}

vec2 getDiffuseUV()
{
    vec3 uv = vec3(v_UVCoord1, 1.0);
    #ifdef HAS_DIFFUSE_MAP
    uv.xy = u_DiffuseUVSet < 1 ? v_UVCoord1 : v_UVCoord2;
    #ifdef HAS_DIFFUSE_UV_TRANSFORM
    uv *= u_DiffuseUVTransform;
    #endif
    #endif
    // 使用实例ID调整UV
    return uv.xy + v_AtlasOffset;
}

//BEGIN funtions.glsl/////////////////////////////
// textures.glsl needs to be included

const float M_PI = 3.141592653589793;
const float c_MinReflectance = 0.04;

in vec3 v_Position;

#ifdef HAS_NORMALS
#ifdef HAS_TANGENTS
in mat3 v_TBN;
#else
in vec3 v_Normal;
#endif
#endif

#ifdef HAS_VERTEX_COLOR_VEC3
in vec3 v_Color;
#endif
#ifdef HAS_VERTEX_COLOR_VEC4
in vec4 v_Color;
#endif

struct AngularInfo
{
    float NdotL;// cos angle between normal and light direction
    float NdotV;// cos angle between normal and view direction
    float NdotH;// cos angle between normal and half vector
    float LdotH;// cos angle between light direction and half vector

    float VdotH;// cos angle between view direction and half vector

    vec3 padding;
};

//This is called by matallic-roughness.frag as the basis for color
vec4 getVertexColor()
{
    vec4 color = vec4(1.0, 1.0, 1.0, 1.0);

    #ifdef HAS_VERTEX_COLOR_VEC3
    color.rgba = v_Color;
    #endif
    #ifdef HAS_VERTEX_COLOR_VEC4
    color = v_Color;
    #endif

    return color;
}

// Find the normal for this fragment, pulling either from a predefined normal map
// or from the interpolated mesh normal and tangent ins.
vec3 getNormal()
{
    #ifdef HAS_TANGENTS
    vec3 ng = v_TBN[2];
    #elif defined(HAS_NORMALS)
    vec3 ng = v_Normal;
    #else
    vec3 ng = cross(dFdx(v_Position), dFdy(v_Position));
    #endif
    ng *= inversesqrt(max(dot(ng, ng), 1e-24));

    #ifdef HAS_NORMAL_MAP
    vec2 uv = getNormalUV();
    vec3 detail = (2.0 * texture(u_NormalSampler, uv).rgb - 1.0) * vec3(u_NormalScale, u_NormalScale, 1.0);
    #ifdef HAS_TANGENTS
    mat3 tbn = v_TBN;
    #else
    vec3 dx = dFdx(v_Position), dy = dFdy(v_Position);
    vec2 du = dFdx(uv), dv = dFdy(uv);
    float handedness = sign(du.x * dv.y - du.y * dv.x);
    vec3 t = (dx * dv.y - dy * du.y) * handedness;
    vec3 b = (dy * du.x - dx * dv.x) * handedness;
    t -= ng * dot(ng, t);
    if (dot(t, t) < 1e-20) return ng;
    t = normalize(t);
    vec3 axis = cross(ng, t);
    mat3 tbn = mat3(t, axis * sign(dot(axis, b)), ng);
    #endif
    return normalize(tbn * detail);
    #else
    return ng;
    #endif
}

float getPerceivedBrightness(vec3 vector)
{
    return sqrt(0.299 * vector.r * vector.r + 0.587 * vector.g * vector.g + 0.114 * vector.b * vector.b);
}

// https://github.com/KhronosGroup/glTF/blob/master/extensions/2.0/Khronos/KHR_materials_pbrSpecularGlossiness/examples/convert-between-workflows/js/three.pbrUtilities.js#L34
float solveMetallic(vec3 diffuse, vec3 specular, float oneMinusSpecularStrength) {
    float specularBrightness = getPerceivedBrightness(specular);

    if (specularBrightness < c_MinReflectance) {
        return 0.0;
    }

    float diffuseBrightness = getPerceivedBrightness(diffuse);

    float a = c_MinReflectance;
    float b = diffuseBrightness * oneMinusSpecularStrength / (1.0 - c_MinReflectance) + specularBrightness - 2.0 * c_MinReflectance;
    float c = c_MinReflectance - specularBrightness;
    float D = b * b - 4.0 * a * c;

    return clamp((-b + sqrt(D)) / (2.0 * a), 0.0, 1.0);
}

AngularInfo getAngularInfo(vec3 pointToLight, vec3 normal, vec3 view)
{
    // Standard one-letter names
    vec3 n = normalize(normal);// Outward direction of surface point
    vec3 v = normalize(view);// Direction from surface point to view
    vec3 l = normalize(pointToLight);// Direction from surface point to light
    vec3 h = (l + v) * inversesqrt(max(dot(l + v, l + v), 1e-8));// Direction of the vector between l and v

    float NdotL = clamp(dot(n, l), 0.0, 1.0);
    float NdotV = clamp(dot(n, v), 0.0, 1.0);
    float NdotH = clamp(dot(n, h), 0.0, 1.0);
    float LdotH = clamp(dot(l, h), 0.0, 1.0);
    float VdotH = clamp(dot(v, h), 0.0, 1.0);

    return AngularInfo(
    NdotL,
    NdotV,
    NdotH,
    LdotH,
    VdotH,
    vec3(0, 0, 0)
    );
}


// KHR_lights_punctual extension.
// see https://github.com/KhronosGroup/glTF/tree/master/extensions/2.0/Khronos/KHR_lights_punctual

struct Light
{
    vec3 direction;
    float range;

    vec3 color;
    float intensity;

    vec3 position;
    float innerConeCos;

    float outerConeCos;
    int type;

    vec2 padding;
};

const int LightType_Directional = 0;
const int LightType_Point = 1;
const int LightType_Spot = 2;

#ifdef USE_PUNCTUAL
uniform Light u_Lights[LIGHT_COUNT];
#endif

#if defined(MATERIAL_SPECULARGLOSSINESS) || defined(MATERIAL_METALLICROUGHNESS)
uniform float u_MetallicFactor;
uniform float u_RoughnessFactor;
uniform vec4 u_BaseColorFactor;
#endif

#ifdef MATERIAL_SPECULARGLOSSINESS
uniform vec3 u_SpecularFactor;
uniform vec4 u_DiffuseFactor;
uniform float u_GlossinessFactor;
#endif

#ifdef ALPHAMODE_MASK
uniform float u_AlphaCutoff;
#endif

uniform vec3 u_Camera;
uniform highp int u_SceneLightCount;
uniform vec3 u_ScenePosition[SCENE_LIGHTS];
uniform vec3 u_SceneColour[SCENE_LIGHTS];
uniform vec3 u_SceneAttenuation[SCENE_LIGHTS];

uniform int u_MipCount;

struct MaterialInfo
{
    float perceptualRoughness;// roughness value, as authored by the model creator (input to shader)
    vec3 reflectance0;// full reflectance color (normal incidence angle)

    float alphaRoughness;// roughness mapped to a more linear change in the roughness (proposed by [2])
    vec3 diffuseColor;// color contribution from diffuse lighting

    vec3 reflectance90;// reflectance color at grazing angle
    vec3 specularColor;// color contribution from specular lighting
};

// Calculation of the lighting contribution from an optional Image Based Light source.
// Precomputed Environment Maps are required uniform inputs and are computed as outlined in [1].
// See our README.md on Environment Maps [3] for additional discussion.
#ifdef USE_IBL
vec3 getIBLContribution(MaterialInfo materialInfo, vec3 n, vec3 v)
{
    float NdotV = clamp(dot(n, v), 0.0, 1.0);

    float lod = clamp(materialInfo.perceptualRoughness * float(u_MipCount), 0.0, float(u_MipCount));
    vec3 reflection = normalize(reflect(-v, n));

    vec2 brdfSamplePoint = clamp(vec2(NdotV, materialInfo.perceptualRoughness), vec2(0.0, 0.0), vec2(1.0, 1.0));
    // retrieve a scale and bias to F0. See [1], Figure 3
    vec2 brdf = texture(u_brdfLUT, brdfSamplePoint).rg;

    //    vec4 diffuseSample = textureCube(u_DiffuseEnvSampler, n); ORIGINAL
    vec4 diffuseSample = texture(u_DiffuseEnvSampler, n);

    #ifdef USE_TEX_LOD
    //ORIGINAL
    //    vec4 specularSample = textureCubeLodEXT(u_SpecularEnvSampler, reflection, lod);
    vec4 specularSample = textureLod(u_SpecularEnvSampler, reflection, lod);
    #else
    //ORIGINAL
    //    vec4 specularSample = textureCube(u_SpecularEnvSampler, reflection);
    vec4 specularSample = texture(u_SpecularEnvSampler, reflection);
    #endif

    #ifdef USE_HDR
    // Already linear.
    vec3 diffuseLight = diffuseSample.rgb;
    vec3 specularLight = specularSample.rgb;
    #else
    vec3 diffuseLight = SRGBtoLINEAR(diffuseSample).rgb;
    vec3 specularLight = SRGBtoLINEAR(specularSample).rgb;
    #endif

    vec3 diffuse = diffuseLight * materialInfo.diffuseColor;
    vec3 specular = specularLight * (materialInfo.specularColor * brdf.x + brdf.y);

    return diffuse + specular;
}
#endif

// Lambert lighting
// see https://seblagarde.wordpress.com/2012/01/08/pi-or-not-to-pi-in-game-lighting-equation/
vec3 diffuse(MaterialInfo materialInfo)
{
    return materialInfo.diffuseColor / M_PI;
}

// The following equation models the Fresnel reflectance term of the spec equation (aka F())
// Implementation of fresnel from [4], Equation 15
vec3 specularReflection(MaterialInfo materialInfo, AngularInfo angularInfo)
{
    return materialInfo.reflectance0 + (materialInfo.reflectance90 - materialInfo.reflectance0) * pow(clamp(1.0 - angularInfo.VdotH, 0.0, 1.0), 5.0);
}

// Smith Joint GGX
// Note: Vis = G / (4 * NdotL * NdotV)
// see Eric Heitz. 2014. Understanding the Masking-Shadowing Function in Microfacet-Based BRDFs. Journal of Computer Graphics Techniques, 3
// see Real-Time Rendering. Page 331 to 336.
// see https://google.github.io/filament/Filament.md.html#materialsystem/specularbrdf/geometricshadowing(specularg)
float visibilityOcclusion(MaterialInfo materialInfo, AngularInfo angularInfo)
{
    float NdotL = angularInfo.NdotL;
    float NdotV = angularInfo.NdotV;
    float alphaRoughnessSq = materialInfo.alphaRoughness * materialInfo.alphaRoughness;

    float GGXV = NdotL * sqrt(NdotV * NdotV * (1.0 - alphaRoughnessSq) + alphaRoughnessSq);
    float GGXL = NdotV * sqrt(NdotL * NdotL * (1.0 - alphaRoughnessSq) + alphaRoughnessSq);

    float GGX = GGXV + GGXL;
    if (GGX > 0.0)
    {
        return 0.5 / GGX;
    }
    return 0.0;
}

// The following equation(s) model the distribution of microfacet normals across the area being drawn (aka D())
// Implementation from "Average Irregularity Representation of a Roughened Surface for Ray Reflection" by T. S. Trowbridge, and K. P. Reitz
// Follows the distribution function recommended in the SIGGRAPH 2013 course notes from EPIC Games [1], Equation 3.
float microfacetDistribution(MaterialInfo materialInfo, AngularInfo angularInfo)
{
    float alphaRoughnessSq = materialInfo.alphaRoughness * materialInfo.alphaRoughness;
    float f = (angularInfo.NdotH * alphaRoughnessSq - angularInfo.NdotH) * angularInfo.NdotH + 1.0;
    return alphaRoughnessSq / (M_PI * f * f);
}

vec3 getPointShade(vec3 pointToLight, MaterialInfo materialInfo, vec3 normal, vec3 view)
{
    AngularInfo angularInfo = getAngularInfo(pointToLight, normal, view);

    if (angularInfo.NdotL > 0.0 && angularInfo.NdotV > 0.0)
    {
        // Calculate the shading terms for the microfacet specular shading model
        vec3 F = specularReflection(materialInfo, angularInfo);
        float Vis = visibilityOcclusion(materialInfo, angularInfo);
        float D = microfacetDistribution(materialInfo, angularInfo);

        // Calculation of analytical lighting contribution
        vec3 diffuseContrib = (1.0 - F) * diffuse(materialInfo);
        vec3 specContrib = F * Vis * D;

        // Obtain final intensity as reflectance (BRDF) scaled by the energy of the light (cosine law)
        return angularInfo.NdotL * (diffuseContrib + specContrib);
    }

    return vec3(0.0, 0.0, 0.0);
}

// https://github.com/KhronosGroup/glTF/blob/master/extensions/2.0/Khronos/KHR_lights_punctual/README.md#range-property
float getRangeAttenuation(float range, float distance)
{
    if (range <= 0.0)
    {
        // negative range means unlimited
        return 1.0;
    }
    return max(min(1.0 - pow(distance / range, 4.0), 1.0), 0.0) / pow(distance, 2.0);
}

// https://github.com/KhronosGroup/glTF/blob/master/extensions/2.0/Khronos/KHR_lights_punctual/README.md#inner-and-outer-cone-angles
float getSpotAttenuation(vec3 pointToLight, vec3 spotDirection, float outerConeCos, float innerConeCos)
{
    float actualCos = dot(normalize(spotDirection), normalize(-pointToLight));
    if (actualCos > outerConeCos)
    {
        if (actualCos < innerConeCos)
        {
            return smoothstep(outerConeCos, innerConeCos, actualCos);
        }
        return 1.0;
    }
    return 0.0;
}

vec3 applyDirectionalLight(Light light, MaterialInfo materialInfo, vec3 normal, vec3 view)
{
    vec3 pointToLight = -light.direction;
    vec3 shade = getPointShade(pointToLight, materialInfo, normal, view);
    return light.intensity * light.color * shade;
}

vec3 applyPointLight(Light light, MaterialInfo materialInfo, vec3 normal, vec3 view)
{
    vec3 pointToLight = light.position - v_Position;
    float distance = length(pointToLight);
    float attenuation = getRangeAttenuation(light.range, distance);
    vec3 shade = getPointShade(pointToLight, materialInfo, normal, view);
    return attenuation * light.intensity * light.color * shade;
}

vec3 applySpotLight(Light light, MaterialInfo materialInfo, vec3 normal, vec3 view)
{
    vec3 pointToLight = light.position - v_Position;
    float distance = length(pointToLight);
    float rangeAttenuation = getRangeAttenuation(light.range, distance);
    float spotAttenuation = getSpotAttenuation(pointToLight, light.direction, light.outerConeCos, light.innerConeCos);
    vec3 shade = getPointShade(pointToLight, materialInfo, normal, view);
    return rangeAttenuation * spotAttenuation * light.intensity * light.color * shade;
}

#include <mapLighting.glsl>

// Only static scenery is in this depth texture. Character proxies cannot self-shadow.
uniform highp sampler2DShadow u_SceneryDepth;
uniform mat4 u_SceneryMatrix;
uniform bool u_ReceiveShadow;

float sceneryTransmission() {
    if (!u_ReceiveShadow) return 1.0;
    vec3 uvz = (u_SceneryMatrix * vec4(v_Position, 1.0)).xyz;
    if (any(lessThan(uvz, vec3(0.001))) || any(greaterThan(uvz, vec3(0.999)))) return 1.0;
    uvz.z -= 0.00015;
    return mix(0.28, 1.0, texture(u_SceneryDepth, uvz));
}

// One microfacet light plus inexpensive diffuse local lights, including the player's lamp.
vec3 shadeScene(MaterialInfo m, vec3 n, vec3 v) {
    float hemi = 0.5 + 0.5 * n.y;
    vec3 sun = pow(max(u_SceneColour[0], vec3(0.0)), vec3(GAMMA));
    vec3 fill = mix(vec3(0.98, 0.91, 0.86), vec3(0.91, 0.96, 1.05), hemi);
    // Painted character textures need some fill even when facing away from the sun.
    vec3 color = (m.diffuseColor + 0.24 * m.specularColor) * fill
               * (0.38 + 0.17 * hemi) * (0.30 + 0.70 * sun) * mix(1.0, mapAmbient(), 0.5);
    color += mapLight(v_Position, n, v, m.diffuseColor, m.specularColor, m.perceptualRoughness);
    sun *= cloudTransmission(v_Position) * sceneryTransmission();
    for (int i = 0; i < SCENE_LIGHTS; i++) {
        if (i >= u_SceneLightCount) break;
        if (!any(greaterThan(u_SceneColour[i], vec3(0.0)))) continue;
        vec3 delta = u_ScenePosition[i] - v_Position;
        float d = length(delta);
        if (d < 0.0001) continue;
        vec3 l = delta / d;
        float att = max(dot(u_SceneAttenuation[i], vec3(1.0, d, d*d)), 0.001);
        if (i == 0) {
            color += getPointShade(l, m, n, v) * sun * (M_PI * 0.64 / att);
        } else {
            vec3 local = pow(max(u_SceneColour[i], vec3(0.0)), vec3(GAMMA));
            color += m.diffuseColor * local * (0.45 * max(dot(n, l), 0.0) / max(att, 0.5));
        }
    }
    vec3 peak = max(color - 0.8, vec3(0.0));
    return min(color, vec3(0.8)) + peak / (1.0 + 5.0 * peak);
}

// Apply after tone mapping so legacy and PBR use the same flash envelope.
vec3 hitTint(vec3 rgb, float rim) {
    if (v_HitFlash.x == 0.0) return rgb;
    float strength = abs(v_HitFlash.x);
    float boss = v_HitFlash.y;
    bool critical = v_HitFlash.x < 0.0;
    vec3 warm = critical ? vec3(1.0, 0.42, 0.26) : vec3(1.0, 0.91, 0.78);
    vec3 edge = critical ? vec3(1.0, 0.09, 0.025) : vec3(1.0, 0.43, 0.17);
    float weight = mix(1.0 - 0.54 * boss, 1.15 + 0.85 * boss, rim);
    return mix(rgb, mix(warm, edge, rim), strength * weight);
}

void main()
{
    // Metallic and Roughness material properties are packed together
    // In glTF, these factors can be specified by fixed scalar values
    // or from a metallic-roughness map
    float perceptualRoughness = 0.0;
    float metallic = 0.0;
    vec4 baseColor = vec4(0.0, 0.0, 0.0, 1.0);
    vec3 diffuseColor = vec3(0.0);
    vec3 specularColor= vec3(0.0);
    vec3 f0 = vec3(0.04);

    #ifdef MATERIAL_SPECULARGLOSSINESS

    #ifdef HAS_SPECULAR_GLOSSINESS_MAP
    vec4 sgSample = SRGBtoLINEAR(texture(u_SpecularGlossinessSampler, getSpecularGlossinessUV()));
    perceptualRoughness = (1.0 - sgSample.a * u_GlossinessFactor);// glossiness to roughness
    f0 = sgSample.rgb * u_SpecularFactor;// specular
    #else
    f0 = u_SpecularFactor;
    perceptualRoughness = 1.0 - u_GlossinessFactor;
    #endif// ! HAS_SPECULAR_GLOSSINESS_MAP

    #ifdef HAS_DIFFUSE_MAP
    baseColor = SRGBtoLINEAR(texture(u_DiffuseSampler, getDiffuseUV())) * u_DiffuseFactor;
    #else
    baseColor = u_DiffuseFactor;
    #endif// !HAS_DIFFUSE_MAP

    baseColor *= getVertexColor();

    // f0 = specular
    specularColor = f0;
    float oneMinusSpecularStrength = 1.0 - max(max(f0.r, f0.g), f0.b);
    diffuseColor = baseColor.rgb * oneMinusSpecularStrength;

    #ifdef DEBUG_METALLIC
    // do conversion between metallic M-R and S-G metallic
    metallic = solveMetallic(baseColor.rgb, specularColor, oneMinusSpecularStrength);
    #endif// ! DEBUG_METALLIC

    #endif// ! MATERIAL_SPECULARGLOSSINESS

    #ifdef MATERIAL_METALLICROUGHNESS

    metallic = u_MetallicFactor;
    perceptualRoughness = u_RoughnessFactor;
    #ifdef HAS_METALLIC_ROUGHNESS_MAP
    if (u_SceneLightCount > 0) {
        vec4 mr = texture(u_MetallicRoughnessSampler, getMetallicRoughnessUV());
        perceptualRoughness *= mr.g;
        metallic *= mr.b;
    }
    #endif

    // The albedo may be defined from a base texture or a flat color
    #ifdef HAS_BASE_COLOR_MAP
    baseColor = SRGBtoLINEAR(texture(u_BaseColorSampler, getBaseColorUV())) * u_BaseColorFactor;
    #else
    baseColor = u_BaseColorFactor;
    #endif

    baseColor *= getVertexColor();

    diffuseColor = baseColor.rgb * (1.0 - metallic);
    if (u_SceneLightCount == 0) diffuseColor *= 1.0 - f0;

    specularColor = mix(f0, baseColor.rgb, metallic);

    #endif// ! MATERIAL_METALLICROUGHNESS

    #ifdef ALPHAMODE_MASK
    if (baseColor.a < u_AlphaCutoff)
    {
        discard;
    }
    baseColor.a = 1.0;
    #endif

    #ifdef ROLE_DEPTH
    // RGBA clothing and hair use BLEND in RenderMaterial. Keep their solid texels.
    #if !defined(ALPHAMODE_OPAQUE) && !defined(ALPHAMODE_MASK)
    if (baseColor.a < 0.5) discard;
    #endif
    return;
    #endif

    #ifdef ALPHAMODE_OPAQUE
    baseColor.a = 1.0;
    #endif

    #ifdef MATERIAL_UNLIT
    fragColor = vec4(hitTint(LINEARtoSRGB(baseColor.rgb), 0.0), baseColor.a);
    return;
    #endif

    vec3 view = normalize(u_Camera - v_Position);
    float hitRim = 0.0;
    vec3 color = diffuseColor;
    if (u_SceneLightCount > 0) {
        perceptualRoughness = clamp(perceptualRoughness, 0.18, 1.0);
        metallic = clamp(metallic, 0.0, 1.0);

        // Roughness is authored as perceptual roughness; as is convention,
        // convert to material roughness by squaring the perceptual roughness [2].
        float alphaRoughness = perceptualRoughness * perceptualRoughness;

        // Compute reflectance.
        float reflectance = max(max(specularColor.r, specularColor.g), specularColor.b);

        vec3 specularEnvironmentR0 = specularColor.rgb;
        // Anything less than 2% is physically impossible and is instead considered to be shadowing. Compare to "Real-Time-Rendering" 4th editon on page 325.
        vec3 specularEnvironmentR90 = vec3(clamp(reflectance * 50.0, 0.0, 1.0));

        MaterialInfo materialInfo = MaterialInfo(
        perceptualRoughness,
        specularEnvironmentR0,
        alphaRoughness,
        diffuseColor,
        specularEnvironmentR90,
        specularColor
        );

        vec3 normal = getNormal();
        if (dot(normal, view) < 0.0) normal = -normal;
        color = shadeScene(materialInfo, normal, view);
        if (v_HitFlash.x != 0.0) {
            float edge = 1.0 - clamp(dot(normal, view), 0.0, 1.0);
            hitRim = edge * edge;
        }
        #ifdef USE_IBL
        color += getIBLContribution(materialInfo, normal, view);
        #endif
    }

    float ao = 1.0;
    // Apply optional PBR terms for additional (optional) shading
    #ifdef HAS_OCCLUSION_MAP
    ao = texture(u_OcclusionSampler, getOcclusionUV()).r;
    color = mix(color, color * ao, u_OcclusionStrength);
    #endif

    vec3 emissive = u_EmissiveFactor;
    #ifdef HAS_EMISSIVE_MAP
    emissive *= SRGBtoLINEAR(texture(u_EmissiveSampler, getEmissiveUV())).rgb;
    #endif
    color += emissive;

    if (v_InstanceGlow.a > 0.0) {
        // Keep texture detail while making the instance's VIP hue dominate the weapon.
        float detail = clamp(dot(baseColor.rgb, vec3(0.2126, 0.7152, 0.0722)), 0.0, 1.0);
        vec3 faceNormal = cross(dFdx(v_Position), dFdy(v_Position));
        faceNormal /= max(length(faceNormal), 0.00001);
        float rim = pow(1.0 - clamp(abs(dot(faceNormal, view)), 0.0, 1.0), 2.0);
        vec3 tint = mix(vec3(0.18), v_InstanceGlow.rgb, 0.82);
        color *= mix(vec3(1.0), tint, min(v_InstanceGlow.a, 1.0) * 0.75);
        vec3 weaponEmission = v_InstanceGlow.rgb * (0.35 + 0.65 * sqrt(detail)) * (1.0 + 0.35 * rim);
        weaponEmission += vec3(0.045 + 0.075 * detail);
        color += weaponEmission * v_InstanceGlow.a;
    }

    #ifndef DEBUG_OUTPUT// no debug

    // regular shading
    fragColor = vec4(hitTint(toneMap(color), hitRim), baseColor.a);

    #else// debug output

    #ifdef DEBUG_METALLIC
    fragColor.rgb = vec3(metallic);
    #endif

    #ifdef DEBUG_ROUGHNESS
    fragColor.rgb = vec3(perceptualRoughness);
    #endif

    #ifdef DEBUG_NORMAL
    #ifdef HAS_NORMAL_MAP
    fragColor.rgb = texture(u_NormalSampler, getNormalUV()).rgb;
    #else
    fragColor.rgb = vec3(0.5, 0.5, 1.0);
    #endif
    #endif

    #ifdef DEBUG_BASECOLOR
    fragColor.rgb = LINEARtoSRGB(baseColor.rgb);
    #endif

    #ifdef DEBUG_OCCLUSION
    fragColor.rgb = vec3(ao);
    #endif

    #ifdef DEBUG_EMISSIVE
    fragColor.rgb = LINEARtoSRGB(emissive);
    #endif

    #ifdef DEBUG_F0
    fragColor.rgb = vec3(f0);
    #endif

    #ifdef DEBUG_ALPHA
    fragColor.rgb = vec3(baseColor.a);
    #endif

    fragColor.a = 1.0;

    #endif// !DEBUG_OUTPUT

}
