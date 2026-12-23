package com.xiaoyuezhu.app.scanner

/**
 * Thrown by [CalibrationProcessor] when the calibration sheet cannot be
 * located or its structure does not match the template.
 *
 * The message is user-facing Chinese text with concrete counts, e.g.
 * "仅定位到 75/100 个气泡（检测到 80 个候选），请重新校准" or
 * "第 3 题识别到 3 个选项，预期 4 个，请重新校准".
 */
class CalibrationException(message: String) : Exception(message)
