import {
  Activity, ArrowLeftRight, Box, Building, Clock, Code, Coffee, Compass, Container, Cpu, Database, FileCode, Flame,
  FlaskConical, Funnel, GitBranch, Globe, KeyRound, Layers, Lock, MessagesSquare, Network, Package, Puzzle, Radio,
  Route, ShieldHalf, Shuffle, Siren, Sparkles, Table, Terminal, TrendingUp, WavesHorizontal, Zap, type LucideIcon,
} from 'lucide-react'

const ICONS: Record<string, LucideIcon> = {
  activity: Activity, 'arrow-left-right': ArrowLeftRight, box: Box, building: Building, clock: Clock, code: Code,
  coffee: Coffee, compass: Compass, container: Container, cpu: Cpu, database: Database, 'file-code': FileCode,
  filter: Funnel, flame: Flame, 'flask-conical': FlaskConical, 'git-branch': GitBranch, globe: Globe,
  'key-round': KeyRound, layers: Layers, lock: Lock, 'messages-square': MessagesSquare, network: Network,
  package: Package, puzzle: Puzzle, radio: Radio, route: Route, 'shield-half': ShieldHalf, shuffle: Shuffle,
  siren: Siren, sparkles: Sparkles, table: Table, terminal: Terminal, 'trending-up': TrendingUp,
  waves: WavesHorizontal, zap: Zap,
}

export function ModuleIcon({ name, className }: { name: string; className?: string }) {
  const Icon = ICONS[name] ?? Box
  return <Icon className={className} aria-hidden />
}
