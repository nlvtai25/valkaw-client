export namespace core {
	
	export class Config {
	    launcherVersion: string;
	    javaPath: string;
	    gameDir: string;
	    version: string;
	    profile: string;
	    gpu: string;
	    username: string;
	    memoryMB: number;
	    windowWidth: number;
	    windowHeight: number;
	    autoUpdate: boolean;
	    afterRun: string;
	    platform: string;
	    gpuPref: number;
	    savedAccounts?: Array<string>;
	
	    static createFrom(source: any = {}) {
	        return new Config(source);
	    }
	
	    constructor(source: any = {}) {
	        if ('string' === typeof source) source = JSON.parse(source);
	        this.launcherVersion = source["launcherVersion"];
	        this.javaPath = source["javaPath"];
	        this.gameDir = source["gameDir"];
	        this.version = source["version"];
	        this.profile = source["profile"];
	        this.gpu = source["gpu"];
	        this.username = source["username"];
	        this.memoryMB = source["memoryMB"];
	        this.windowWidth = source["windowWidth"];
	        this.windowHeight = source["windowHeight"];
	        this.autoUpdate = source["autoUpdate"];
	        this.afterRun = source["afterRun"];
	        this.platform = source["platform"];
	        this.gpuPref = source["gpuPref"];
	        this.savedAccounts = source["savedAccounts"];
	    }
	}
	export class GameState {
	    running: boolean;
	    pid: number;
	    started: number;
	    profile: string;
	    version: string;
	
	    static createFrom(source: any = {}) {
	        return new GameState(source);
	    }
	
	    constructor(source: any = {}) {
	        if ('string' === typeof source) source = JSON.parse(source);
	        this.running = source["running"];
	        this.pid = source["pid"];
	        this.started = source["started"];
	        this.profile = source["profile"];
	        this.version = source["version"];
	    }
	}
	export class JavaRuntimeInfo {
	    major: number;
	    mcRange: string;
	    status: string;
	    path: string;
	
	    static createFrom(source: any = {}) {
	        return new JavaRuntimeInfo(source);
	    }
	
	    constructor(source: any = {}) {
	        if ('string' === typeof source) source = JSON.parse(source);
	        this.major = source["major"];
	        this.mcRange = source["mcRange"];
	        this.status = source["status"];
	        this.path = source["path"];
	    }
	}
	export class ProfileMod {
	    name: string;
	    filename: string;
	    enabled: boolean;
	    conflict: boolean;
	    sizeKB: number;
	
	    static createFrom(source: any = {}) {
	        return new ProfileMod(source);
	    }
	
	    constructor(source: any = {}) {
	        if ('string' === typeof source) source = JSON.parse(source);
	        this.name = source["name"];
	        this.filename = source["filename"];
	        this.enabled = source["enabled"];
	        this.conflict = source["conflict"];
	        this.sizeKB = source["sizeKB"];
	    }
	}
	export class QuickResumeItem {
	    kind: string;
	    name: string;
	    target: string;
	    meta: string;
	
	    static createFrom(source: any = {}) {
	        return new QuickResumeItem(source);
	    }
	
	    constructor(source: any = {}) {
	        if ('string' === typeof source) source = JSON.parse(source);
	        this.kind = source["kind"];
	        this.name = source["name"];
	        this.target = source["target"];
	        this.meta = source["meta"];
	    }
	}
	export class GPU {
	    id: string;
	    name: string;
	    vendor: string;
	    address: string;
	
	    static createFrom(source: any = {}) {
	        return new GPU(source);
	    }
	
	    constructor(source: any = {}) {
	        if ('string' === typeof source) source = JSON.parse(source);
	        this.id = source["id"];
	        this.name = source["name"];
	        this.vendor = source["vendor"];
	        this.address = source["address"];
	    }
	}
	export class Instance {
	    id: string;
	    name: string;
	    mcVersion: string;
	    loader: string;
	    loaderVersion: string;
	    javaOverride: string;
	    javaArgs: string;
	    afterRun: string;
	    memoryMB: number;
	    memoryOverride: boolean;
	    memoryMinMB: number;
	    memoryMaxMB: number;
	    // Go type: time
	    created: any;
	    modpackSlug?: string;
	    modpackName?: string;
	
	    static createFrom(source: any = {}) {
	        return new Instance(source);
	    }
	
	    constructor(source: any = {}) {
	        if ('string' === typeof source) source = JSON.parse(source);
	        this.id = source["id"];
	        this.name = source["name"];
	        this.mcVersion = source["mcVersion"];
	        this.loader = source["loader"];
	        this.loaderVersion = source["loaderVersion"];
	        this.javaOverride = source["javaOverride"];
	        this.javaArgs = source["javaArgs"];
	        this.afterRun = source["afterRun"];
	        this.memoryMB = source["memoryMB"];
	        this.memoryOverride = source["memoryOverride"];
	        this.memoryMinMB = source["memoryMinMB"];
	        this.memoryMaxMB = source["memoryMaxMB"];
	        this.created = this.convertValues(source["created"], null);
	        this.modpackSlug = source["modpackSlug"];
	        this.modpackName = source["modpackName"];
	    }
	
		convertValues(a: any, classs: any, asMap: boolean = false): any {
		    if (!a) {
		        return a;
		    }
		    if (a.slice && a.map) {
		        return (a as any[]).map(elem => this.convertValues(elem, classs));
		    } else if ("object" === typeof a) {
		        if (asMap) {
		            for (const key of Object.keys(a)) {
		                a[key] = new classs(a[key]);
		            }
		            return a;
		        }
		        return new classs(a);
		    }
		    return a;
		}
	}
	export class Prereq {
	    java: boolean;
	    javaText: string;
	    files: boolean;
	    filesText: string;
	    graphics: boolean;
	    graphicsApi: string;
	    graphicsText: string;
	    ready: boolean;
	
	    static createFrom(source: any = {}) {
	        return new Prereq(source);
	    }
	
	    constructor(source: any = {}) {
	        if ('string' === typeof source) source = JSON.parse(source);
	        this.java = source["java"];
	        this.javaText = source["javaText"];
	        this.files = source["files"];
	        this.filesText = source["filesText"];
	        this.graphics = source["graphics"];
	        this.graphicsApi = source["graphicsApi"];
	        this.graphicsText = source["graphicsText"];
	        this.ready = source["ready"];
	    }
	}
	export class VulkanCheck {
	    supported: boolean;
	    loader: boolean;
	    verified: boolean;
	    device: string;
	    apiVersion: string;
	    driverVersion: string;
	    reason: string;
	    fix: string;
	    fixText: string;
	    driverUrl: string;
	    summary: string;
	
	    static createFrom(source: any = {}) {
	        return new VulkanCheck(source);
	    }
	
	    constructor(source: any = {}) {
	        if ('string' === typeof source) source = JSON.parse(source);
	        this.supported = source["supported"];
	        this.loader = source["loader"];
	        this.verified = source["verified"];
	        this.device = source["device"];
	        this.apiVersion = source["apiVersion"];
	        this.driverVersion = source["driverVersion"];
	        this.reason = source["reason"];
	        this.fix = source["fix"];
	        this.fixText = source["fixText"];
	        this.driverUrl = source["driverUrl"];
	        this.summary = source["summary"];
	    }
	}

}

