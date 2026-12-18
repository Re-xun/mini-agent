export interface ScenarioPreset {
  id: string;
  label: string;
  shortLabel: string;
  prompt: string;
}

export const SCENARIO_PRESETS: ScenarioPreset[] = [
  {
    id: "weather-todo",
    label: "窗口1: 查北京明天天气并记待办",
    shortLabel: "查天气并记待办",
    prompt: "查一下北京明天天气，并帮我记一个带伞待办"
  },
  {
    id: "pure-followup",
    label: "纯对话追问: 追问温度与穿衣建议",
    shortLabel: "纯对话追问",
    prompt: "刚说的温度是多少？适合穿什么？"
  },
  {
    id: "tool-followup",
    label: "带工具追问: 算总价并列待办",
    shortLabel: "带工具追问",
    prompt: "再帮我算下买2把39.5元的伞多少钱，并列出待办"
  },
  {
    id: "weekly-report",
    label: "窗口2: 写周报并记待办",
    shortLabel: "写周报记待办",
    prompt: "帮我读取周报规范文档，并记一个周五前提交周报的待办"
  },
  {
    id: "calculator",
    label: "工具测试: 数学表达式计算",
    shortLabel: "数学计算",
    prompt: "计算 (125 + 75) * 3 / 4 + sqrt(16)"
  },
  {
    id: "search",
    label: "工具测试: 知识库检索",
    shortLabel: "知识库检索",
    prompt: "搜索 自研 Agent 四层架构设计"
  }
];
