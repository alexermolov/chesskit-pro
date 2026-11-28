import LinearProgressBar from "@/components/LinearProgressBar";
import { Icon } from "@iconify/react";
import {
  Grid2 as Grid,
  Typography,
  useMediaQuery,
  useTheme,
} from "@mui/material";
import { useAtomValue } from "jotai";
import { useTranslation } from "next-i18next";
import { evaluationProgressAtom } from "../states";
import AnalyzeButton from "./analyzeButton";
import GamePanel from "./gamePanel";
import LoadGame from "./loadGame";
import ToggleEngineLinesButton from "./toggleEngineLinesButton";
import BoardEditorButton from "./boardEditorButton";

export default function PanelHeader() {
  const { t } = useTranslation("chess");
  const theme = useTheme();
  const isMobile = useMediaQuery(theme.breakpoints.down("sm"));
  const evaluationProgress = useAtomValue(evaluationProgressAtom);

  return (
    <Grid
      container
      justifyContent="center"
      alignItems="center"
      rowGap={isMobile ? 1 : 2}
      size={12}
    >
      <Grid
        container
        justifyContent="center"
        alignItems="center"
        columnGap={1}
        size={12}
      >
        <Icon icon="streamline:clipboard-check" height={isMobile ? 20 : 24} />

        <Typography variant={isMobile ? "h6" : "h5"} align="center">
          {t("game_management")}
        </Typography>
      </Grid>

      <Grid
        container
        justifyContent="center"
        alignItems="center"
        rowGap={isMobile ? 1 : 2}
        columnGap={isMobile ? 1 : 12}
        size={12}
        sx={
          isMobile
            ? {
                "& .MuiButton-root": {
                  minWidth: 0,
                  fontSize: "0.85rem",
                  padding: "3px 10px",
                },
                "& .MuiButton-startIcon": {
                  marginRight: "4px",
                },
              }
            : undefined
        }
      >
        <GamePanel />
        <LoadGame />
        <AnalyzeButton />
        <ToggleEngineLinesButton />
        <BoardEditorButton />
        <LinearProgressBar value={evaluationProgress} label={t("analyzing")} />
      </Grid>
    </Grid>
  );
}
