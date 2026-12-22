/** GET /api/v1/runtime: mirrors com.javadeeplab.publicdemo.dto.RuntimeInfo. */
export interface RuntimeInfo {
  publicDemo: boolean
  dataResetMinutes: number | null
}
