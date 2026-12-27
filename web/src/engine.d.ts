declare module '@engine' {
  export class WebMatch {
    constructor(activeJson: string | null, settingsJson: string | null, nowMs: number)
    settingsJson(): string
    applySettings(settingsJson: string, nowMs: number): void
    tap(team: string, nowMs: number): void
    undo(nowMs: number): void
    undoQuiet(nowMs: number): void
    chooseFirstServer(team: string, nowMs: number): void
    dismissServe(): void
    editStart(): string
    editSet(us: number, them: number): string
    canReach(targetJson: string): boolean
    setScore(targetJson: string, nowMs: number): boolean
    readScore(nowMs: number): void
    newMatch(nowMs: number): void
    quitMatch(nowMs: number): void
    setServer(team: string, nowMs: number): void
    oneMoreSet(nowMs: number): void
    onSpeech(alternatives: string[], sessionId: number, nowMs: number): string
    takeEffects(): string
    view(): string
  }
  export const WebHistory: {
    getInstance(): {
      summary(recordJson: string, langCode: string): string
      report(recordJson: string, langCode: string): string
      timeline(recordJson: string, langCode: string): string
      commandGuide(langCode: string): string
      sample(settingsJson: string): string
      recordList(langCode: string, short: boolean): string
    }
  }
}
