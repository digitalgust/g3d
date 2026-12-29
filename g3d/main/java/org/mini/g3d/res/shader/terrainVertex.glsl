#version 330


in vec3 position;
in vec2 textureCoordinates;
in vec3 normal;
in float alphaValue;

out vec2 pass_textureCoordinates;
out vec3 surfaceNormal;
out vec3 toCameraVector;
out float visibility;
out vec4 shadowMapCoord;
out vec3 characterCoord;
uniform mat4 characterMatrix;
out vec3 pass_pos;
out float distanceToCam;
out float angleToXZ;
out float pass_alpha;
out float pass_viewDepth;

uniform mat4 transformationMatrix;
uniform mat4 projectionMatrix;
uniform mat4 viewMatrix;
uniform mat4 depthBiasMVPMatrix;

const float density = 0.0075;
const float gradient = 2.0;

float radiansToDegrees(float radians) {
    return radians * 180.0 / 3.14159265358979323846;
}


void main(void) {

    vec4 worldPosition = transformationMatrix * vec4(position, 1.0);
    pass_pos = worldPosition.xyz;
    vec4 positionRelativeToCam = viewMatrix * worldPosition;
    pass_viewDepth = -positionRelativeToCam.z;
    gl_Position = projectionMatrix * positionRelativeToCam;
    pass_textureCoordinates = textureCoordinates;
    pass_alpha = alphaValue;

    characterCoord = (characterMatrix * worldPosition).xyz;
    shadowMapCoord = depthBiasMVPMatrix * vec4(position, 1.0);

    surfaceNormal = (transformationMatrix * vec4(normal, 0.0)).xyz;
    toCameraVector = (inverse(viewMatrix) * vec4(0.0, 0.0, 0.0, 1.0)).xyz - worldPosition.xyz;

    float distance = length(positionRelativeToCam.xyz);
    visibility = exp(-pow((distance * density), gradient));
    visibility = clamp(visibility, 0.50, 1.0);

    distanceToCam = distance;

    //计算当前面与xz平面的夹角，单位为弧度
    vec3 yAxis = vec3(0.0, 1.0, 0.0);
    float cosTheta = clamp(dot(normalize(surfaceNormal), yAxis), -1.0, 1.0);
    angleToXZ = acos(cosTheta);

}
