type Nullable<T> = T | null | undefined
export declare class WebMatch {
    constructor(activeJson: Nullable<string>, settingsJson: Nullable<string>, nowMs: number);
    settingsJson(): string;
    applySettings(settingsJson: string, nowMs: number): void;
    tap(team: string, nowMs: number): void;
    undo(nowMs: number): void;
    undoQuiet(nowMs: number): void;
    readScore(nowMs: number): void;
    newMatch(nowMs: number): void;
    quitMatch(nowMs: number): void;
    chooseFirstServer(team: string, nowMs: number): void;
    dismissServe(): void;
    editStart(): string;
    editSet(us: number, them: number): string;
    canReach(targetJson: string): boolean;
    setScore(targetJson: string, nowMs: number): boolean;
    setServer(team: string, nowMs: number): void;
    oneMoreSet(nowMs: number): void;
    onSpeech(alternatives: Array<string>, sessionId: number, nowMs: number): string;
    static commit$default($this: WebMatch, e: any/* ScoreEvent */, a: Nullable<any>/* Nullable<Announcement> */, displayCall?: Nullable<string>): void;
    takeEffects(): string;
    view(): string;
    static get Companion(): {
        get ARM_WINDOW_MS(): any/* Long */;
        get CONFIRM_WINDOW_MS(): any/* Long */;
        get SAY_AGAIN_EVERY_MS(): any/* Long */;
    };
}
export declare const WebHistory: {
    getInstance(): {
        summary(recordJson: string, langCode: string): string;
        report(recordJson: string, langCode: string): string;
        timeline(recordJson: string, langCode: string): string;
        commandGuide(langCode: string): string;
        recordList(langCode: string, shortCalls: boolean): string;
        sample(settingsJson: string): string;
    };
};