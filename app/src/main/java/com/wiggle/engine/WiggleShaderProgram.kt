package com.wiggle.engine

import android.opengl.GLES30

class WiggleShaderProgram {

    private var programId: Int = 0
    var textureUniformLocation: Int = -1
        private set
    var glossUniformLocation: Int = -1
        private set
    var chromaticUniformLocation: Int = -1
        private set
    var showGridUniformLocation: Int = -1
        private set
    var showHeatmapUniformLocation: Int = -1
        private set
    var hasTextureUniformLocation: Int = -1
        private set
    var aspectUniformLocation: Int = -1
        private set
    var viewZoomUniformLocation: Int = -1
        private set
    var viewPanUniformLocation: Int = -1
        private set
    var viewRotUniformLocation: Int = -1
        private set
    var layerShiftUniformLocation: Int = -1
        private set
    var layerScaleUniformLocation: Int = -1
        private set

    fun compile() {
        val vertexShader = compileShader(GLES30.GL_VERTEX_SHADER, VERTEX_SHADER_SRC)
        val fragmentShader = compileShader(GLES30.GL_FRAGMENT_SHADER, FRAGMENT_SHADER_SRC)

        val program = GLES30.glCreateProgram()
        check(program != 0) { "Failed to create OpenGL ES 3.0 program" }

        GLES30.glAttachShader(program, vertexShader)
        GLES30.glAttachShader(program, fragmentShader)
        GLES30.glLinkProgram(program)

        val linkStatus = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] == 0) {
            val log = GLES30.glGetProgramInfoLog(program)
            GLES30.glDeleteProgram(program)
            error("Program link failed: $log")
        }

        GLES30.glDeleteShader(vertexShader)
        GLES30.glDeleteShader(fragmentShader)

        programId = program
        textureUniformLocation = GLES30.glGetUniformLocation(programId, "uTexture")
        glossUniformLocation = GLES30.glGetUniformLocation(programId, "uGlossIntensity")
        chromaticUniformLocation = GLES30.glGetUniformLocation(programId, "uChromaticIntensity")
        showGridUniformLocation = GLES30.glGetUniformLocation(programId, "uShowGrid")
        showHeatmapUniformLocation = GLES30.glGetUniformLocation(programId, "uShowHeatmap")
        hasTextureUniformLocation = GLES30.glGetUniformLocation(programId, "uHasTexture")
        aspectUniformLocation = GLES30.glGetUniformLocation(programId, "uAspect")
        viewZoomUniformLocation = GLES30.glGetUniformLocation(programId, "uViewZoom")
        viewPanUniformLocation = GLES30.glGetUniformLocation(programId, "uViewPan")
        viewRotUniformLocation = GLES30.glGetUniformLocation(programId, "uViewRot")
        layerShiftUniformLocation = GLES30.glGetUniformLocation(programId, "uLayerShift")
        layerScaleUniformLocation = GLES30.glGetUniformLocation(programId, "uLayerScale")
    }

    fun use() {
        GLES30.glUseProgram(programId)
    }

    fun release() {
        if (programId != 0) {
            GLES30.glDeleteProgram(programId)
            programId = 0
        }
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES30.glCreateShader(type)
        check(shader != 0) { "Failed to create shader of type $type" }

        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)

        val compiled = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            val log = GLES30.glGetShaderInfoLog(shader)
            GLES30.glDeleteShader(shader)
            error("Shader compile failed: $log")
        }
        return shader
    }

    companion object {
        private const val VERTEX_SHADER_SRC = """#version 300 es
            layout(location = 0) in vec2 aPosition;
            layout(location = 1) in vec2 aTexCoord;
            layout(location = 2) in vec2 aGridCoord;
            layout(location = 3) in vec2 aDeform;
            layout(location = 4) in float aWeight;

            uniform float uAspect;
            uniform float uViewZoom;
            uniform vec2 uViewPan;
            uniform float uViewRot;
            uniform vec2 uLayerShift;
            uniform float uLayerScale;

            out vec2 vTexCoord;
            out vec2 vGridCoord;
            out vec2 vDeform;
            out float vWeight;

            void main() {
                vec2 pos = aPosition * uLayerScale + uLayerShift;

                // Isotropic canvas zoom, rotation, and pan (ibis Paint X style)
                vec2 iso = vec2(pos.x, pos.y * uAspect);
                float c = cos(uViewRot);
                float s = sin(uViewRot);
                vec2 rotIso = vec2(iso.x * c - iso.y * s, iso.x * s + iso.y * c);
                vec2 zoomedNdc = vec2(rotIso.x * uViewZoom, (rotIso.y * uViewZoom) / max(uAspect, 0.01));
                vec2 finalPos = zoomedNdc + uViewPan;

                gl_Position = vec4(finalPos, 0.0, 1.0);
                vTexCoord = aTexCoord;
                vGridCoord = aGridCoord;
                vDeform = aDeform;
                vWeight = aWeight;
            }
        """

        private const val FRAGMENT_SHADER_SRC = """#version 300 es
            precision mediump float;

            in vec2 vTexCoord;
            in vec2 vGridCoord;
            in vec2 vDeform;
            in float vWeight;

            uniform sampler2D uTexture;
            uniform float uGlossIntensity;
            uniform float uChromaticIntensity;
            uniform float uShowGrid;
            uniform float uShowHeatmap;
            uniform float uHasTexture;

            out vec4 fragColor;

            vec3 heatmapGradient(float w) {
                float t = clamp(w, 0.0, 1.0);
                if (t < 0.25) return mix(vec3(0.08, 0.24, 0.88), vec3(0.0, 0.82, 0.95), t * 4.0);
                if (t < 0.50) return mix(vec3(0.0, 0.82, 0.95), vec3(0.15, 0.88, 0.28), (t - 0.25) * 4.0);
                if (t < 0.75) return mix(vec3(0.15, 0.88, 0.28), vec3(0.98, 0.88, 0.12), (t - 0.50) * 4.0);
                return mix(vec3(0.98, 0.88, 0.12), vec3(0.96, 0.16, 0.22), (t - 0.75) * 4.0);
            }

            void main() {
                if (uHasTexture < 0.5) {
                    fragColor = vec4(0.05, 0.06, 0.10, 1.0);
                    return;
                }

                float deformMag = length(vDeform);

                vec4 baseColor = texture(uTexture, vTexCoord);
                if (uChromaticIntensity > 0.001 && deformMag > 0.002) {
                    vec2 dir = vDeform / max(deformMag, 0.0001);
                    float shift = clamp(deformMag * 0.11 * uChromaticIntensity, 0.0, 0.022);
                    vec2 offset = dir * shift;
                    float r = texture(uTexture, vTexCoord + offset).r;
                    float b = texture(uTexture, vTexCoord - offset).b;
                    baseColor = vec4(r, baseColor.g, b, baseColor.a);
                }

                vec3 finalRgb = baseColor.rgb;

                if (uGlossIntensity > 0.001 && deformMag > 0.002) {
                    vec2 slope = vec2(dFdx(deformMag), dFdy(deformMag)) * 32.0 + vDeform * 3.5;
                    vec3 normal = normalize(vec3(-slope.x, slope.y, 0.42));
                    vec3 lightDir = normalize(vec3(-0.45, 0.72, 0.52));
                    float spec = pow(max(dot(normal, lightDir), 0.0), 8.0);
                    float mask = smoothstep(0.003, 0.045, deformMag);
                    finalRgb += vec3(1.0, 0.98, 1.0) * spec * mask * uGlossIntensity * 0.85;
                }

                if (uShowHeatmap > 0.5) {
                    vec3 heat = heatmapGradient(vWeight);
                    finalRgb = mix(finalRgb, heat, 0.56);
                }

                if (uShowGrid > 0.5) {
                    vec2 grid = abs(fract(vGridCoord - 0.5) - 0.5) / fwidth(vGridCoord);
                    float line = min(grid.x, grid.y);
                    float gridAlpha = 1.0 - min(line, 1.0);
                    vec3 lineColor = mix(vec3(0.0, 0.9, 1.0), vec3(1.0, 0.3, 0.5), clamp(deformMag * 4.5, 0.0, 1.0));
                    finalRgb = mix(finalRgb, lineColor, gridAlpha * 0.55);
                }

                fragColor = vec4(finalRgb, baseColor.a);
            }
        """
    }
}
