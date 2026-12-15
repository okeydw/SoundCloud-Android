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
#ifdef __cplusplus
}
#endif
#endif
