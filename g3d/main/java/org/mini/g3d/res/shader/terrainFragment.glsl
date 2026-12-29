#version 330 

//${MAX_LIGHT_DEFINE_IN_PROGRAM}
#ifndef MAX_LIGHT
#define MAX_LIGHT  4
#endif

//2x2 Bayer阈值(棋盘), 与4x4级联可得到16级有序抖动
float bayer2(vec2 a) {
    a = floor(a);
    return fract(a.x / 2.0 + a.y * a.y * 0.75);
}

in vec2 pass_textureCoordinates;
in vec3 surfaceNormal;
in vec3 toCameraVector;
in float visibility;
in vec4 shadowMapCoord;
in float distanceToCam;
in float angleToXZ;
in float pass_alpha;
in vec3 pass_pos;
in float pass_viewDepth;

out vec4 out_Color;

uniform sampler2D backgroundTexture;
uniform sampler2D rTexture;
uniform sampler2D gTexture;
uniform sampler2D bTexture;
uniform sampler2D backgroundNormal;
uniform sampler2D rNormal;
uniform sampler2D gNormal;
uniform sampler2D bNormal;
uniform vec4 layers[4]; // roughness, metallic, emission, map format (0 absent, 1 RGB, 2 packed)
#ifdef LEGACY_SURFACE
const float normalStrength = 0.0;
const bool useBrdf = false;
#elif defined(PACKED_TERRAIN)
uniform float normalStrength;
const bool useBrdf = true;
#else
uniform float normalStrength;
uniform bool useBrdf;
#endif
uniform sampler2D blendMap;
uniform sampler2DShadow shadowMap;
uniform sampler2DShadow characterMap;
uniform float characterStrength;
in vec3 characterCoord;

uniform vec3 lightPosition[MAX_LIGHT];
uniform vec3 lightColour[MAX_LIGHT];
uniform vec3 attenuation[MAX_LIGHT];
uniform float shineDamper;
uniform float reflectivity;
uniform vec3 skyColour;
uniform float transparencyDistance;//离摄像机多远的物体进行透明处理
uniform vec4 cutawayTarget;   // xyz: followed character's feet; w: foreground depth limit
uniform vec4 cutawaySettings; // enabled, ground protection height, full fade height, opacity

// Low-frequency world-space variation, stable while the camera moves.
float terrainNoise(vec2 p) {
    vec2 cell = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    vec4 seeds = vec4(dot(cell, vec2(127.1, 311.7)),
                      dot(cell + vec2(1.0, 0.0), vec2(127.1, 311.7)),
                      dot(cell + vec2(0.0, 1.0), vec2(127.1, 311.7)),
                      dot(cell + vec2(1.0, 1.0), vec2(127.1, 311.7)));
    vec4 values = fract(sin(seeds) * 43758.5453);
    return mix(mix(values.x, values.y, f.x), mix(values.z, values.w, f.x), f.y);
}

//include surface.glsl

vec3 terrainNormal(vec3 n, vec3 detail) {
    // XZ projection stretches texels on cliffs. Fade out there and leave vertical skirts
    // untouched. Keep this varying branch after the implicit-LOD texture lookups.
    if (n.y <= 0.15 || normalStrength <= 0.0 || all(equal(detail.xy, vec2(0.0)))) return n;
    detail.xy *= normalStrength * smoothstep(0.15, 0.75, n.y);
    // Terrain U follows +X along a row, V follows +Z. On flat ground T x N = +Z.
    vec3 tangent = normalize(vec3(n.y, -n.x, 0.0));
    vec3 bitangent = cross(tangent, n);
    return normalize(tangent * detail.x + bitangent * detail.y + n * detail.z);
}

float terrainShadow() {
    vec3 coord = shadowMapCoord.xyz / shadowMapCoord.w;
    vec2 texel = 1.0 / vec2(textureSize(shadowMap, 0));
    if (coord.z <= 0.0 || coord.z >= 1.0 ||
        any(lessThan(coord.xy, texel)) || any(greaterThan(coord.xy, vec2(1.0) - texel))) return 1.0;
    vec2 offset = texel * 0.75;
    float shade = texture(shadowMap, vec3(coord.xy + vec2(-offset.x, -offset.y), coord.z));
    shade += texture(shadowMap, vec3(coord.xy + vec2(offset.x, -offset.y), coord.z));
    shade += texture(shadowMap, vec3(coord.xy + vec2(-offset.x, offset.y), coord.z));
    shade += texture(shadowMap, vec3(coord.xy + vec2(offset.x, offset.y), coord.z));
    return mix(0.42, 1.0, shade * 0.25);
}

// Separate coverage preserves contact in lamp pools, even inside an existing building shadow.
float characterVisibility() {
    if (characterStrength <= 0.0) return 1.0;
    vec3 uvz = characterCoord;
    float edge = max(abs(uvz.x - 0.5), abs(uvz.y - 0.5));
    if (edge >= 0.498 || uvz.z <= 0.0 || uvz.z >= 1.0) return 1.0;
    uvz.z -= 0.00012;
    float lit;
    if (useBrdf) {
        vec2 d = 0.66 / vec2(textureSize(characterMap, 0));
        lit = 0.25 * (texture(characterMap, uvz + vec3( d.x,  d.y, 0.0))
                    + texture(characterMap, uvz + vec3(-d.x,  d.y, 0.0))
                    + texture(characterMap, uvz + vec3( d.x, -d.y, 0.0))
                    + texture(characterMap, uvz + vec3(-d.x, -d.y, 0.0)));
    } else {
        lit = texture(characterMap, uvz);
    }
    return 1.0 - characterStrength * (1.0 - lit) * (1.0 - smoothstep(0.42, 0.498, edge));
}

void main(void) {

    vec4 blendMapColour = texture(blendMap, pass_textureCoordinates);

    // Painted RGB can sum above one at transitions; keep all weights positive.
    vec3 weights = clamp(blendMapColour.rgb, 0.0, 1.0);
    float backTextureAmount = max(1.0 - (weights.r + weights.g + weights.b), 0.0);
    float weightSum = max(backTextureAmount + weights.r + weights.g + weights.b, 0.001);
    weights /= weightSum;
    backTextureAmount /= weightSum;
    vec2 tiledCoords = pass_textureCoordinates * 16.0;//tile size
    Surface s = Surface(vec3(0.0), vec3(0.0), vec3(0.0), 0.0, 0.0, 0.0);
#ifdef LEGACY_SURFACE
    s.colour = texture(backgroundTexture, tiledCoords).rgb * backTextureAmount
             + texture(rTexture, tiledCoords).rgb * weights.r
             + texture(gTexture, tiledCoords).rgb * weights.g
             + texture(bTexture, tiledCoords).rgb * weights.b;
#else
    addLayer(s, texture(backgroundTexture, tiledCoords).rgb, backgroundNormal,
             tiledCoords, layers[0], backTextureAmount, useBrdf);
    addLayer(s, texture(rTexture, tiledCoords).rgb, rNormal, tiledCoords, layers[1], weights.r, useBrdf);
    addLayer(s, texture(gTexture, tiledCoords).rgb, gNormal, tiledCoords, layers[2], weights.g, useBrdf);
    addLayer(s, texture(bTexture, tiledCoords).rgb, bNormal, tiledCoords, layers[3], weights.b, useBrdf);
#endif
    float variation = terrainNoise(pass_pos.xz * 0.12);
    s.colour *= mix(vec3(0.94, 0.95, 0.93), vec3(1.04, 1.025, 0.99), variation);

    float shadow_visibility = terrainShadow();

    vec3 unitNormal = terrainNormal(normalize(surfaceNormal), s.detail);
    vec3 unitVectorToCamera = normalize(toCameraVector);

    float hemisphere = unitNormal.y * 0.5 + 0.5;
    vec3 ambientTint = mix(vec3(0.86, 0.84, 0.80), vec3(0.90, 0.96, 1.06), hemisphere);
    if (useBrdf) {
        out_Color = vec4(shadeMaterial(s, unitNormal, unitVectorToCamera, ambientTint, hemisphere, shadow_visibility, 0.0), 1.0);
    } else {
        out_Color = vec4(shadeLegacy(s.colour, unitNormal, unitVectorToCamera, ambientTint, hemisphere, shadow_visibility), 1.0);
    }
#ifndef LEGACY_SURFACE
    out_Color.rgb *= characterVisibility();
#endif
    out_Color = mix(vec4(skyColour, 1.0), out_Color, visibility);
    float terrainOpacity = pass_alpha;
    if (cutawaySettings.x > 0.5) {
        // No slope test: raised horizontal platforms can hide an entire combat area too.
        // Keep terrain at foot level solid, fading all elevated foreground across the view.
        float aboveGround = smoothstep(cutawaySettings.y, cutawaySettings.z, pass_pos.y - cutawayTarget.y);
        float foreground = 1.0 - smoothstep(cutawayTarget.w - 2.0, cutawayTarget.w, pass_viewDepth);
        float amount = aboveGround * foreground;
        terrainOpacity *= mix(1.0, cutawaySettings.w, amount);
    }
    //裙边渐隐带和前景遮挡统一使用多级点透: 保留的片元完全不透明且写深度,
    //丢弃的片元不碰帧缓冲, 不产生alpha混合不写深度的深度缓冲问题,
    //FBO的alpha也保持1(避免nanovg合成透出UI背景), 坐标先mod 4防止大坐标下浮点精度破坏图案
    if (terrainOpacity < 1.0) {
        vec2 fp = mod(gl_FragCoord.xy, 4.0);
        float threshold = bayer2(0.5 * fp) * 0.25 + bayer2(fp); // 4x4 Bayer, 16级
        if (terrainOpacity <= threshold) {
            discard;
        }
    }

    //旧坡度规则作为关闭新模式时的兼容回退；两种点透不能叠加，避免图案冲突。
    //注意：angleToXZ实际上是法线与Y轴的夹角
    //裙边(侧面)例外: 裙边法线纯水平(y恒为0), 而地表法线y分量恒为正(calculateNormal固定y=2),
    //用normal.y是否为0判别, 裙边不需要也不应该点透
    if (cutawaySettings.x < 0.5 && angleToXZ > PI * 5.0 / 12.0) {  // 75度
        if (distanceToCam < transparencyDistance) {
            if (abs(surfaceNormal.y) > 1e-5) {
                // 创建棋盘格图案
                float mx = mod(gl_FragCoord.x, 2.0);
                float my = mod(gl_FragCoord.y, 2.0);
                if ((mx < 1.0 && my < 1.0) || (mx >= 1.0 && my >= 1.0)) {
                    discard; // 丢弃片段，形成透明效果
                }
            }
        }
    }
}
