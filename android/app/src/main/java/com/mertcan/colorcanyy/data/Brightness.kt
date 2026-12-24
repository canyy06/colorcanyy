package com.mertcan.colorcanyy.data

import kotlin.math.abs
import kotlin.math.floor

/**
 * The engine has no brightness. This one moves the lights and the darks of the tone curve by the same amount, so it needs no
 * place of its own to be kept: it is their average, and the difference between them stays what the Curve section made it.
 */
const val BRIGHTNESS = "brightness"
private const val LIGHTS = "curve.lights"
private const val DARKS = "curve.darks"

/** The adjustments of the engine that [control] stands for. */
fun engineControls(control: String) = if (control == BRIGHTNESS) listOf(LIGHTS, DARKS) else listOf(control)

/** The same adjustments with the brightness they come to. */
fun Map<String, Control>.withBrightness(): Map<String, Control> {
    val lights = this[LIGHTS] ?: return this
    val darks = this[DARKS] ?: return this
    val spec = lights.spec.copy(id = BRIGHTNESS, label = "Brightness")
    return this + (BRIGHTNESS to Control(spec, average(lights.value, darks.value, spec.step)))
}

/**
 * [values] as the engine knows them. The brightness goes on from [from]: for all of a drag that is where the drag began, so that
 * a value which was stopped at its end gets its distance back when the finger returns.
 */
fun engineValues(values: Map<String, Double>, from: Map<String, Control>): Map<String, Double> {
    val brightness = values[BRIGHTNESS] ?: return values
    val lights = from.getValue(LIGHTS)
    val darks = from.getValue(DARKS)
    val spec = lights.spec
    // one that is at its end stays there and the other goes on: every average can be reached
    fun moved(steps: Int) = listOf(lights, darks).map { (it.value + steps * spec.step).coerceIn(spec.min, spec.max) }
    val most = ((spec.max - spec.min) / spec.step).toInt()
    // the average is there half a step before both are
    if (brightness >= spec.max) return values - BRIGHTNESS + listOf(LIGHTS, DARKS).zip(moved(most))
    val steps = (-most..most).sortedBy(::abs).first { steps -> moved(steps).let { (a, b) -> abs(average(a, b, spec.step) - brightness) < spec.step / 2 } }
    return values - BRIGHTNESS + listOf(LIGHTS, DARKS).zip(moved(steps))
}

/** On a step of the slider; a half goes up, which gives every step of the two its own average. */
private fun average(a: Double, b: Double, step: Double) = floor((a + b) / 2 / step + 0.5) * step
