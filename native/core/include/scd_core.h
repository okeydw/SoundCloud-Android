#ifndef SCD_MOBILE_CORE_H
#define SCD_MOBILE_CORE_H
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif
char *scd_core_init(const char *input);
uint64_t scd_core_prepare(void);
char *scd_core_execute(const char *input);
char *scd_core_cache(const char *input);
void scd_core_cancel(uint64_t id);
void scd_core_free(char *value);
uint64_t scd_dsp_create(uint32_t sample_rate, uint16_t channels);
void scd_dsp_destroy(uint64_t handle);
void scd_dsp_reset(uint64_t handle);
uint8_t scd_dsp_is_bypassed(uint64_t handle);
void scd_dsp_set_eq(uint64_t handle, uint8_t enabled, const double *gains10, uint8_t has_preamp, double preamp);
void scd_dsp_set_fx(uint64_t handle, uint8_t premium, float reverb, float room, float warmth, uint8_t eight_d, float eight_d_hz, float bass_db);
void scd_dsp_set_gain(uint64_t handle, float gain);
int32_t scd_dsp_process_interleaved_f32(uint64_t handle, float *ptr, uint32_t frames, uint16_t channels);
int32_t scd_dsp_process_interleaved_i16(uint64_t handle, int16_t *ptr, uint32_t frames, uint16_t channels);
int32_t scd_dsp_process_planar_f32(uint64_t handle, float *const *planes, uint32_t frames, uint16_t channels);
char *scd_dsp_stats_json(uint64_t handle);
char *scd_dsp_trace_json(uint64_t handle);
#ifdef __cplusplus
}
#endif
#endif
