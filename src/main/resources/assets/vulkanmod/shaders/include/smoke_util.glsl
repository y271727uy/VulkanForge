float smokeWave(vec2 position, float time) {
    float phase = dot(position, vec2(0.24, 0.12)) - time * 6.2831853;
    return 0.25 + 0.75 * (0.5 + 0.5 * sin(phase));
}
